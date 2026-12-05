#ifndef PIXIV_ECH_H
#define PIXIV_ECH_H

#include <stddef.h>
#include <stdint.h>

#define PIXIV_ECH_REQUIRED 1u
#define PIXIV_ECH_NO_SNI 2u

#define PIXIV_ECH_OK 0
#define PIXIV_ECH_REJECTED 1
#define PIXIV_ECH_CERTIFICATE 2
#define PIXIV_ECH_CONNECT_TIMEOUT 3
#define PIXIV_ECH_SOCKET_TIMEOUT 4
#define PIXIV_ECH_OTHER 5
#define PIXIV_ECH_CANCELLED 6
#define PIXIV_ECH_TLS_HANDSHAKE 7

typedef struct PixivEchClient PixivEchClient;
typedef struct PixivEchCall PixivEchCall;

typedef struct {
    const char *method;
    const char *url;
    const char *headers;
    const uint8_t *body;
    size_t body_len;
    uint64_t connect_timeout_ms;
    uint64_t socket_timeout_ms;
} PixivEchRequest;

typedef struct {
    uint16_t status;
    uint16_t http_version; /* 10、11、20 分别表示 HTTP/1.0、1.1、2。 */
    const uint8_t *headers;
    size_t headers_len;
    const char *peer_ip;
    uint16_t tls_version; /* 12、13 分别表示 TLS 1.2、1.3，0 表示未知。 */
    uint32_t tls_policy;
    uint8_t reused; /* 此连接之前已返回过响应头时为 1。 */
} PixivEchHead;

typedef void (*PixivEchHeadCallback)(void *, int32_t, const PixivEchHead *);
typedef void (*PixivEchReadCallback)(void *, int32_t, const uint8_t *, size_t);

/* Rust 分配客户端和请求句柄；调用方分别释放一次，不得与同一指针的其他操作并发。
 * 释放客户端后，已开始的请求仍持有自己的引用。释放请求立即取消未完成的 Rust 任务。
 * 路由和请求的所有借用数据均在调用返回前复制。0 毫秒表示不设时限。
 * 非空请求句柄和成功排队的读取各保证一次异步回调，取消时也一样。
 * 调用方负责管理回调上下文，收到回调前须保持有效；空句柄或读取排队失败时由调用方回收。
 * 回调参数由 Rust 分配，仅在回调执行期间有效。读取成功且长度为 0 表示 EOF。
 * 同一请求只允许顺序读取，每次至多返回 64 KiB。回调应快速返回，不得阻塞。 */
PixivEchClient *pixiv_ech_client_new(void);
void pixiv_ech_client_free(PixivEchClient *client);
int32_t pixiv_ech_set_route(const PixivEchClient *client, const char *host, const char *ips,
                           uint32_t policy, const uint8_t *ech, size_t ech_len);
PixivEchCall *pixiv_ech_start(const PixivEchClient *client, const PixivEchRequest *request,
                             void *context, PixivEchHeadCallback callback);
int32_t pixiv_ech_read(const PixivEchCall *call, void *context, PixivEchReadCallback callback);
void pixiv_ech_call_free(PixivEchCall *call);

#endif
