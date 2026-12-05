mod transport;

use std::ffi::{CStr, CString, c_char, c_void};
use std::ptr;
use std::slice;
use std::sync::{Arc, OnceLock};
use tokio::runtime::{Builder, Runtime};
use tokio::sync::mpsc;
use tokio::task::JoinHandle;
use transport::{BodyReader, Deadlines, Engine, Failure, Peer};

#[repr(C)]
pub struct PixivEchRequest {
    method: *const c_char,
    url: *const c_char,
    headers: *const c_char,
    body: *const u8,
    body_len: usize,
    connect_timeout_ms: u64,
    socket_timeout_ms: u64,
}

#[repr(C)]
pub struct PixivEchHead {
    status: u16,
    http_version: u16,
    headers: *const u8,
    headers_len: usize,
    peer_ip: *const c_char,
    tls_version: u16,
    tls_policy: u32,
    reused: u8,
}

type HeadCallback = extern "C" fn(*mut c_void, i32, *const PixivEchHead);
type ReadCallback = extern "C" fn(*mut c_void, i32, *const u8, usize);

pub struct PixivEchClient(Arc<Engine>);

pub struct PixivEchCall {
    task: JoinHandle<()>,
    reads: mpsc::Sender<Callback<ReadCallback>>,
}

impl Drop for PixivEchCall {
    fn drop(&mut self) {
        self.task.abort();
    }
}

struct Callback<F: Copy> {
    callback: Option<F>,
    context: *mut c_void,
    on_cancel: fn(F, *mut c_void),
}

// 上下文由调用方持有，Rust 只传递指针并在运行时线程回调。
unsafe impl<F: Copy + Send> Send for Callback<F> {}

impl<F: Copy> Callback<F> {
    fn complete(mut self, action: impl FnOnce(F, *mut c_void)) {
        if let Some(callback) = self.callback.take() {
            action(callback, self.context);
        }
    }
}

impl<F: Copy> Drop for Callback<F> {
    fn drop(&mut self) {
        if let Some(callback) = self.callback.take() {
            (self.on_cancel)(callback, self.context);
        }
    }
}

fn runtime() -> Option<&'static Runtime> {
    static RUNTIME: OnceLock<Option<Runtime>> = OnceLock::new();
    RUNTIME
        .get_or_init(|| {
            Builder::new_multi_thread()
                .worker_threads(2)
                .enable_all()
                .build()
                .ok()
        })
        .as_ref()
}

unsafe fn string<'a>(value: *const c_char) -> Option<&'a str> {
    if value.is_null() {
        return None;
    }
    unsafe { CStr::from_ptr(value) }.to_str().ok()
}

unsafe fn bytes<'a>(value: *const u8, len: usize) -> Option<&'a [u8]> {
    if len == 0 {
        return Some(&[]);
    }
    if value.is_null() || len > isize::MAX as usize {
        return None;
    }
    Some(unsafe { slice::from_raw_parts(value, len) })
}

#[unsafe(no_mangle)]
pub extern "C" fn pixiv_ech_client_new() -> *mut PixivEchClient {
    Box::into_raw(Box::new(PixivEchClient(Arc::new(Engine::default()))))
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn pixiv_ech_client_free(client: *mut PixivEchClient) {
    if !client.is_null() {
        drop(unsafe { Box::from_raw(client) });
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn pixiv_ech_set_route(
    client: *const PixivEchClient,
    host: *const c_char,
    ips: *const c_char,
    policy: u32,
    ech: *const u8,
    ech_len: usize,
) -> i32 {
    let (Some(client), Some(host), Some(ips), Some(ech)) = (
        unsafe { client.as_ref() },
        unsafe { string(host) },
        unsafe { string(ips) },
        unsafe { bytes(ech, ech_len) },
    ) else {
        return Failure::Other as i32;
    };
    client
        .0
        .set_route(host, ips, policy, ech)
        .err()
        .map_or(0, |error| error as i32)
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn pixiv_ech_start(
    client: *const PixivEchClient,
    request: *const PixivEchRequest,
    context: *mut c_void,
    callback: Option<HeadCallback>,
) -> *mut PixivEchCall {
    let (Some(client), Some(request), Some(callback), Some(runtime)) = (
        unsafe { client.as_ref() },
        unsafe { request.as_ref() },
        callback,
        runtime(),
    ) else {
        return ptr::null_mut();
    };
    let (Some(method), Some(url), Some(headers), Some(body)) = (
        unsafe { string(request.method) },
        unsafe { string(request.url) },
        unsafe { string(request.headers) },
        unsafe { bytes(request.body, request.body_len) },
    ) else {
        return ptr::null_mut();
    };
    let request_data = transport::request(method, url, headers, body.to_vec());
    let deadlines = Deadlines {
        connect_ms: request.connect_timeout_ms,
        socket_ms: request.socket_timeout_ms,
    };
    let engine = client.0.clone();
    let (reads, mut pending_reads) = mpsc::channel::<Callback<ReadCallback>>(1);
    let head = Callback {
        callback: Some(callback),
        context,
        on_cancel: |callback, context| callback(context, Failure::Cancelled as i32, ptr::null()),
    };
    let task = runtime.spawn(async move {
        let result = match request_data {
            Ok(request) => engine.request(request, deadlines).await,
            Err(error) => Err(error),
        };
        let response = match result {
            Ok(response) => response,
            Err(error) => {
                head.complete(|callback, context| callback(context, error as i32, ptr::null()));
                return;
            }
        };

        let (parts, body) = response.into_parts();
        head.complete(|callback, context| {
            let mut headers = Vec::new();
            for (name, value) in &parts.headers {
                headers.extend_from_slice(name.as_str().as_bytes());
                headers.push(b':');
                headers.extend_from_slice(value.as_bytes());
                headers.push(b'\n');
            }
            let peer = parts.extensions.get::<Peer>();
            let ip = peer.and_then(|peer| CString::new(peer.address.to_string()).ok());
            callback(
                context,
                0,
                &PixivEchHead {
                    status: parts.status.as_u16(),
                    http_version: transport::version(parts.version),
                    headers: headers.as_ptr(),
                    headers_len: headers.len(),
                    peer_ip: ip.as_ref().map_or(ptr::null(), |ip| ip.as_ptr()),
                    tls_version: peer.map_or(0, |peer| peer.tls_version),
                    tls_policy: peer.map_or(0, |peer| peer.tls_policy),
                    reused: u8::from(peer.is_some_and(Peer::mark_observed)),
                },
            );
        });
        let mut reader = BodyReader::new(body);
        while let Some(read) = pending_reads.recv().await {
            let result = reader.read(deadlines.socket_ms).await;
            let finished = result.as_ref().map_or(true, |block| block.is_empty());
            read.complete(|callback, context| match result {
                Ok(block) => callback(context, 0, block.as_ptr(), block.len()),
                Err(error) => callback(context, error as i32, ptr::null(), 0),
            });
            if finished {
                break;
            }
        }
    });
    Box::into_raw(Box::new(PixivEchCall { task, reads }))
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn pixiv_ech_read(
    call: *const PixivEchCall,
    context: *mut c_void,
    callback: Option<ReadCallback>,
) -> i32 {
    let (Some(call), Some(callback)) = (unsafe { call.as_ref() }, callback) else {
        return Failure::Other as i32;
    };
    // 未成功排队时，调用方仍拥有上下文，不能执行回调。
    match call.reads.try_send(Callback {
        callback: Some(callback),
        context,
        on_cancel: |callback, context| callback(context, Failure::Cancelled as i32, ptr::null(), 0),
    }) {
        Ok(()) => 0,
        Err(error) => {
            error.into_inner().callback = None;
            Failure::Other as i32
        }
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn pixiv_ech_call_free(call: *mut PixivEchCall) {
    if !call.is_null() {
        drop(unsafe { Box::from_raw(call) });
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::future::pending;
    use std::time::Duration;

    #[test]
    fn aborting_a_pending_read_completes_callback_once() {
        let (sender, receiver) = std::sync::mpsc::channel::<i32>();
        let sender = Box::new(sender);
        let context = (&raw const *sender).cast_mut().cast();
        let callback = Callback {
            callback: Some(notify_test),
            context,
            on_cancel: |callback, context| callback(context, Failure::Cancelled as i32),
        };
        let task = runtime().unwrap().spawn(async move {
            pending::<()>().await;
            drop(callback);
        });
        task.abort();
        assert_eq!(
            receiver.recv_timeout(Duration::from_secs(2)).unwrap(),
            Failure::Cancelled as i32
        );
        assert!(
            runtime()
                .unwrap()
                .block_on(task)
                .unwrap_err()
                .is_cancelled()
        );
        drop(sender);
        assert_eq!(
            receiver.try_recv(),
            Err(std::sync::mpsc::TryRecvError::Disconnected)
        );
    }

    fn notify_test(context: *mut c_void, code: i32) {
        // 测试持有发送端，直到任务停止并完成回调。
        let sender = unsafe { &*context.cast::<std::sync::mpsc::Sender<i32>>() };
        sender.send(code).unwrap();
    }
}
