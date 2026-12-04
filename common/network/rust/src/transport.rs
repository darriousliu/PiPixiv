use http_body_util::{BodyExt, Full};
use hyper::body::{Bytes, Incoming};
use hyper::header::{CONTENT_LENGTH, HOST, HeaderName, HeaderValue, TRANSFER_ENCODING};
use hyper::{Method, Request, Response, Uri, Version};
use hyper_util::client::legacy::Client;
use hyper_util::client::legacy::connect::{Connected, Connection, capture_connection};
use hyper_util::rt::{TokioExecutor, TokioIo, TokioTimer};
use rustls::client::{EchConfig, EchStatus};
use rustls::crypto::aws_lc_rs::{default_provider, hpke::ALL_SUPPORTED_SUITES};
use rustls::internal::msgs::codec::Codec;
use rustls::pki_types::{EchConfigListBytes, ServerName};
use rustls::{ClientConfig, PeerIncompatible, ProtocolVersion};
use rustls_platform_verifier::BuilderVerifierExt;
use std::collections::HashMap;
use std::error::Error;
use std::fmt;
use std::future::Future;
use std::io;
use std::net::{IpAddr, SocketAddr};
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, RwLock};
use std::task::{Context, Poll};
use std::time::Duration;
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};
use tokio::net::TcpStream;
use tokio::sync::watch;
use tokio::time::timeout;
use tokio_io_timeout::TimeoutStream;
use tokio_rustls::{TlsConnector, client::TlsStream};
use tower_service::Service;

const REQUIRE_ECH: u32 = 1;
const NO_SNI: u32 = 2;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(i32)]
pub enum Failure {
    Rejected = 1,
    Certificate = 2,
    ConnectTimeout = 3,
    SocketTimeout = 4,
    Other = 5,
    Cancelled = 6,
    TlsHandshake = 7,
}

impl fmt::Display for Failure {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{self:?}")
    }
}

impl Error for Failure {}

#[derive(PartialEq, Eq)]
enum Policy {
    Ech(Vec<u8>),
    NoSni,
}

struct Route {
    ips: Vec<IpAddr>,
    policy: Policy,
    tls: Arc<ClientConfig>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub struct Deadlines {
    pub connect_ms: u64,
    pub socket_ms: u64,
}

type Routes = Arc<RwLock<HashMap<String, Arc<Route>>>>;
type PooledClient = Client<Connector, Full<Bytes>>;
type Transport = TlsStream<Pin<Box<TimeoutStream<TcpStream>>>>;

#[derive(Default)]
pub struct Engine {
    routes: Routes,
    clients: Mutex<HashMap<Deadlines, PooledClient>>,
}

impl Engine {
    pub fn set_route(&self, host: &str, ips: &str, flag: u32, ech: &[u8]) -> Result<(), Failure> {
        server_name(host)?;
        let policy = match (flag, ech.is_empty()) {
            (REQUIRE_ECH, false) => Policy::Ech(ech.to_vec()),
            (NO_SNI, true) => Policy::NoSni,
            _ => return Err(Failure::Other),
        };
        let ips = ips
            .split(',')
            .map(str::parse)
            .collect::<Result<Vec<_>, _>>()
            .map_err(|_| Failure::Other)?;
        let mut routes = self.routes.write().unwrap();
        if routes
            .get(host)
            .is_some_and(|route| route.ips == ips && route.policy == policy)
        {
            return Ok(());
        }
        let tls = tls_config(&policy)?;
        routes.insert(host.to_owned(), Arc::new(Route { ips, policy, tls }));
        Ok(())
    }

    fn client(&self, deadlines: Deadlines) -> PooledClient {
        let mut clients = self.clients.lock().unwrap();
        if let Some(client) = clients.get(&deadlines) {
            return client.clone();
        }
        let client = Client::builder(TokioExecutor::new())
            .pool_timer(TokioTimer::new())
            .pool_idle_timeout(Duration::from_secs(90))
            .pool_max_idle_per_host(4)
            .build(Connector {
                routes: self.routes.clone(),
                deadlines,
            });
        // 避免动态的超时值长期保留过多连接池。
        if clients.len() >= 8 {
            clients.clear();
        }
        clients.insert(deadlines, client.clone());
        client
    }

    pub async fn request(
        &self,
        mut request: Request<Full<Bytes>>,
        deadlines: Deadlines,
    ) -> Result<Response<Incoming>, Failure> {
        let client = self.client(deadlines);
        if deadlines.socket_ms == 0 {
            return client
                .request(request)
                .await
                .map_err(|error| classify_http(&error));
        }
        let mut connection = capture_connection(&mut request);
        let response = client.request(request);
        tokio::pin!(response);
        let result = tokio::select! {
            result = &mut response => result,
            peer = async {
                let metadata = connection.wait_for_connection_metadata().await;
                let mut extras = hyper::http::Extensions::new();
                if let Some(connection) = metadata.as_ref() {
                    connection.get_extras(&mut extras);
                }
                extras.remove::<Peer>()
            } => {
                match peer {
                    Some(peer) => {
                        let mut activity = peer.activity.subscribe();
                        let idle = async {
                            // 仅在等待响应头时跟踪 I/O，空闲连接仍可被池复用。
                            while let Ok(Ok(())) = with_deadline(deadlines.socket_ms, activity.changed()).await {}
                        };
                        tokio::select! {
                            // 响应和超时同时就绪时以响应为准。
                            biased;
                            result = &mut response => result,
                            _ = idle => return Err(Failure::SocketTimeout),
                        }
                    }
                    None => response.await,
                }
            }
        };
        result.map_err(|error| classify_http(&error))
    }
}

pub fn request(
    method: &str,
    url: &str,
    headers: &str,
    body: Vec<u8>,
) -> Result<Request<Full<Bytes>>, Failure> {
    let method = Method::from_bytes(method.as_bytes()).map_err(|_| Failure::Other)?;
    let uri = url.parse::<Uri>().map_err(|_| Failure::Other)?;
    if method == Method::CONNECT || uri.scheme_str() != Some("https") || uri.host().is_none() {
        return Err(Failure::Other);
    }
    let mut request = Request::builder().method(method).uri(uri);
    for line in headers.lines() {
        let (name, value) = line.split_once(':').ok_or(Failure::Other)?;
        let name = HeaderName::from_bytes(name.as_bytes()).map_err(|_| Failure::Other)?;
        if name == HOST || name == CONTENT_LENGTH || name == TRANSFER_ENCODING {
            continue;
        }
        let value = HeaderValue::from_bytes(value.as_bytes()).map_err(|_| Failure::Other)?;
        request = request.header(name, value);
    }
    request
        .body(Full::new(Bytes::from(body)))
        .map_err(|_| Failure::Other)
}

#[derive(Clone)]
struct Connector {
    routes: Routes,
    deadlines: Deadlines,
}

impl Service<Uri> for Connector {
    type Response = TokioIo<ConnectionIo>;
    type Error = Failure;
    type Future = Pin<Box<dyn Future<Output = Result<Self::Response, Failure>> + Send>>;

    fn poll_ready(&mut self, _: &mut Context<'_>) -> Poll<Result<(), Failure>> {
        Poll::Ready(Ok(()))
    }

    fn call(&mut self, uri: Uri) -> Self::Future {
        let route = uri
            .host()
            .and_then(|host| self.routes.read().unwrap().get(host).cloned());
        let deadlines = self.deadlines;
        Box::pin(async move {
            let route = route.ok_or(Failure::Other)?;
            let name = server_name(uri.host().ok_or(Failure::Other)?)?;
            connect(&route, name, uri.port_u16().unwrap_or(443), deadlines).await
        })
    }
}

#[derive(Clone)]
pub struct Peer {
    pub address: IpAddr,
    pub tls_version: u16,
    pub tls_policy: u32,
    observed: Arc<AtomicBool>,
    activity: watch::Sender<()>,
}

impl Peer {
    pub fn mark_observed(&self) -> bool {
        self.observed.swap(true, Ordering::Relaxed)
    }

    fn record_activity(&self) {
        let _ = self.activity.send(());
    }
}

struct ConnectionIo {
    tls: Transport,
    peer: Peer,
}

impl Connection for ConnectionIo {
    fn connected(&self) -> Connected {
        let connected = Connected::new().extra(self.peer.clone());
        if self.tls.get_ref().1.alpn_protocol() == Some(b"h2") {
            connected.negotiated_h2()
        } else {
            connected
        }
    }
}

impl AsyncRead for ConnectionIo {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        let previous = buf.filled().len();
        let result = Pin::new(&mut self.tls).poll_read(cx, buf);
        if buf.filled().len() > previous {
            self.peer.record_activity();
        }
        result
    }
}

impl AsyncWrite for ConnectionIo {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        let result = Pin::new(&mut self.tls).poll_write(cx, buf);
        if matches!(result, Poll::Ready(Ok(written)) if written > 0) {
            self.peer.record_activity();
        }
        result
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.tls).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.tls).poll_shutdown(cx)
    }
}

async fn connect(
    route: &Route,
    name: ServerName<'static>,
    port: u16,
    deadlines: Deadlines,
) -> Result<TokioIo<ConnectionIo>, Failure> {
    let require_ech = matches!(route.policy, Policy::Ech(_));
    let mut last_tcp_error = Failure::Other;
    for &ip in &route.ips {
        let address = SocketAddr::new(ip, port);
        let tls = match connect_once(address, route.tls.clone(), name.clone(), deadlines).await {
            Ok(tls) => tls,
            Err(ConnectError::Transport(error)) => {
                last_tcp_error = error;
                continue;
            }
            Err(ConnectError::Handshake(error)) if !is_tls_error(&error) => {
                // 握手中途被重置或断开属于链路问题，换下一个 IP 再试。
                last_tcp_error = classify_tls(&error);
                continue;
            }
            Err(ConnectError::Handshake(error)) => {
                let Some(retry) = authenticated_retry_list(&error) else {
                    return Err(classify_tls(&error));
                };
                let config = tls_config(&Policy::Ech(retry))?;
                connect_once(address, config, name, deadlines)
                    .await
                    .map_err(ConnectError::failure)?
            }
        };
        let session = tls.get_ref().1;
        if require_ech && session.ech_status() != EchStatus::Accepted {
            return Err(Failure::Rejected);
        }
        let peer = Peer {
            address: ip,
            tls_version: match session.protocol_version() {
                Some(ProtocolVersion::TLSv1_3) => 13,
                Some(ProtocolVersion::TLSv1_2) => 12,
                _ => 0,
            },
            tls_policy: if require_ech { REQUIRE_ECH } else { NO_SNI },
            observed: Arc::new(AtomicBool::new(false)),
            activity: watch::channel(()).0,
        };
        return Ok(TokioIo::new(ConnectionIo { tls, peer }));
    }
    Err(last_tcp_error)
}

fn server_name(host: &str) -> Result<ServerName<'static>, Failure> {
    match ServerName::try_from(host.to_owned()) {
        Ok(name @ ServerName::DnsName(_)) => Ok(name),
        _ => Err(Failure::Other),
    }
}

fn tls_config(policy: &Policy) -> Result<Arc<ClientConfig>, Failure> {
    let builder = ClientConfig::builder_with_provider(Arc::new(default_provider()));
    let builder = match policy {
        Policy::Ech(bytes) => {
            let config = EchConfig::new(
                EchConfigListBytes::from(bytes.clone()),
                ALL_SUPPORTED_SUITES,
            )
            .map_err(|_| Failure::Rejected)?;
            builder.with_ech(config.into())
        }
        Policy::NoSni => builder.with_safe_default_protocol_versions(),
    }
    .map_err(|_| Failure::Other)?;
    let mut config = builder
        .with_platform_verifier()
        .map_err(|_| Failure::Other)?
        .with_no_client_auth();
    config.enable_sni = matches!(policy, Policy::Ech(_));
    config.alpn_protocols = vec![b"h2".to_vec(), b"http/1.1".to_vec()];
    Ok(Arc::new(config))
}

enum ConnectError {
    Transport(Failure),
    Handshake(io::Error),
}

impl ConnectError {
    fn failure(self) -> Failure {
        match self {
            Self::Transport(failure) => failure,
            Self::Handshake(error) => classify_tls(&error),
        }
    }
}

async fn connect_once(
    address: SocketAddr,
    config: Arc<ClientConfig>,
    name: ServerName<'static>,
    deadlines: Deadlines,
) -> Result<Transport, ConnectError> {
    with_deadline(deadlines.connect_ms, async {
        let tcp = TcpStream::connect(address).await.map_err(|error| {
            ConnectError::Transport(if error.kind() == io::ErrorKind::TimedOut {
                Failure::ConnectTimeout
            } else {
                Failure::Other
            })
        })?;
        let mut stream = TimeoutStream::new(tcp);
        stream.set_write_timeout(
            (deadlines.socket_ms != 0).then(|| Duration::from_millis(deadlines.socket_ms)),
        );
        TlsConnector::from(config)
            .connect(name, Box::pin(stream))
            .await
            .map_err(ConnectError::Handshake)
    })
    .await
    .map_err(|_| ConnectError::Transport(Failure::ConnectTimeout))?
}

fn authenticated_retry_list(error: &io::Error) -> Option<Vec<u8>> {
    // rustls 认证外层握手后才返回重试配置。
    let rustls::Error::PeerIncompatible(PeerIncompatible::ServerRejectedEncryptedClientHello(
        Some(configs),
    )) = error.get_ref()?.downcast_ref::<rustls::Error>()?
    else {
        return None;
    };
    let mut bytes = vec![0, 0];
    for config in configs {
        config.encode(&mut bytes);
    }
    let length = u16::try_from(bytes.len() - 2).ok()?;
    bytes[..2].copy_from_slice(&length.to_be_bytes());
    (length != 0).then_some(bytes)
}

fn is_tls_error(error: &io::Error) -> bool {
    error
        .get_ref()
        .is_some_and(|source| source.downcast_ref::<rustls::Error>().is_some())
}

fn classify_tls(error: &io::Error) -> Failure {
    if error.kind() == io::ErrorKind::TimedOut {
        return Failure::ConnectTimeout;
    }
    match error
        .get_ref()
        .and_then(|source| source.downcast_ref::<rustls::Error>())
    {
        Some(rustls::Error::InvalidCertificate(_)) => Failure::Certificate,
        Some(rustls::Error::PeerIncompatible(
            PeerIncompatible::ServerRejectedEncryptedClientHello(_),
        )) => Failure::Rejected,
        _ => Failure::TlsHandshake,
    }
}

fn classify_http(mut error: &(dyn Error + 'static)) -> Failure {
    loop {
        if let Some(failure) = error.downcast_ref::<Failure>() {
            return *failure;
        }
        if error
            .downcast_ref::<io::Error>()
            .is_some_and(|error| error.kind() == io::ErrorKind::TimedOut)
        {
            return Failure::SocketTimeout;
        }
        match error.source() {
            Some(source) => error = source,
            None => return Failure::Other,
        }
    }
}

pub fn version(version: Version) -> u16 {
    match version {
        Version::HTTP_2 => 20,
        Version::HTTP_10 => 10,
        _ => 11,
    }
}

pub struct BodyReader {
    body: Incoming,
    remaining: Bytes,
}

impl BodyReader {
    pub fn new(body: Incoming) -> Self {
        Self {
            body,
            remaining: Bytes::new(),
        }
    }

    pub async fn read(&mut self, socket_ms: u64) -> Result<Bytes, Failure> {
        with_deadline(socket_ms, async {
            while self.remaining.is_empty() {
                let Some(frame) = self.body.frame().await else {
                    return Ok(Bytes::new());
                };
                if let Ok(data) = frame.map_err(|error| classify_http(&error))?.into_data() {
                    self.remaining = data;
                }
            }
            Ok(self.remaining.split_to(self.remaining.len().min(64 * 1024)))
        })
        .await
        .map_err(|_| Failure::SocketTimeout)?
    }
}

async fn with_deadline<T>(
    millis: u64,
    work: impl Future<Output = T>,
) -> Result<T, tokio::time::error::Elapsed> {
    if millis == 0 {
        Ok(work.await)
    } else {
        timeout(Duration::from_millis(millis), work).await
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use rustls::{CertificateError, ClientConnection, server::Acceptor};

    #[test]
    fn routes_validate_policy_and_replace_existing_ip() {
        let engine = Engine::default();
        assert!(
            engine
                .set_route("i.pximg.net", "192.0.2.1", 3, &[])
                .is_err()
        );
        assert!(
            engine
                .set_route("i.pximg.net", "example.com", 2, &[])
                .is_err()
        );
        assert!(
            engine
                .set_route("i.pximg.net", "192.0.2.1", 2, &[1])
                .is_err()
        );
        assert_eq!(
            engine.set_route("www.pixiv.net", "192.0.2.1", 1, &[1]),
            Err(Failure::Rejected)
        );
        engine
            .set_route("i.pximg.net", "192.0.2.1", 2, &[])
            .unwrap();
        let previous = engine.routes.read().unwrap()["i.pximg.net"].clone();
        engine
            .set_route("i.pximg.net", "192.0.2.2,192.0.2.3", 2, &[])
            .unwrap();
        assert_eq!(previous.ips[0].to_string(), "192.0.2.1");
        let routes = engine.routes.read().unwrap();
        let ips: Vec<_> = routes["i.pximg.net"]
            .ips
            .iter()
            .map(ToString::to_string)
            .collect();
        assert_eq!(ips, ["192.0.2.2", "192.0.2.3"]);
    }

    #[tokio::test]
    async fn unknown_route_cannot_use_dns() {
        let engine = Engine::default();
        let request = request("GET", "https://localhost/", "", vec![]).unwrap();
        let result = engine
            .request(
                request,
                Deadlines {
                    connect_ms: 500,
                    socket_ms: 500,
                },
            )
            .await;
        assert_eq!(result.unwrap_err(), Failure::Other);
    }

    #[test]
    fn tls_errors_keep_distinct_codes() {
        let rejected = io::Error::other(rustls::Error::PeerIncompatible(
            PeerIncompatible::ServerRejectedEncryptedClientHello(None),
        ));
        let invalid = io::Error::other(rustls::Error::InvalidCertificate(
            CertificateError::UnknownIssuer,
        ));
        assert!(is_tls_error(&rejected));
        assert!(!is_tls_error(&io::ErrorKind::ConnectionReset.into()));
        assert_eq!(classify_tls(&rejected), Failure::Rejected);
        assert_eq!(classify_tls(&invalid), Failure::Certificate);
        assert_eq!(
            classify_tls(&io::ErrorKind::TimedOut.into()),
            Failure::ConnectTimeout
        );
        assert_eq!(
            classify_http(&io::Error::from(io::ErrorKind::TimedOut)),
            Failure::SocketTimeout
        );
    }

    #[test]
    fn image_client_hello_omits_sni() {
        for host in ["i.pximg.net", "s.pximg.net"] {
            let mut client = ClientConnection::new(
                tls_config(&Policy::NoSni).unwrap(),
                server_name(host).unwrap(),
            )
            .unwrap();
            let mut wire = Vec::new();
            client.write_tls(&mut wire).unwrap();
            let mut server = Acceptor::default();
            server.read_tls(&mut wire.as_slice()).unwrap();
            assert_eq!(
                server
                    .accept()
                    .unwrap()
                    .unwrap()
                    .client_hello()
                    .server_name(),
                None
            );
        }
    }
}
