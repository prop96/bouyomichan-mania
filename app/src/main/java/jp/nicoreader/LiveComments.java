package jp.nicoreader;

import android.text.Html;
import android.util.Log;
import org.json.JSONObject;
import okhttp3.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.regex.*;

final class LiveComments implements AutoCloseable {
    private final OkHttpClient http = new OkHttpClient.Builder().readTimeout(75, TimeUnit.SECONDS).build();
    private final ScheduledExecutorService control = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService edges = Executors.newSingleThreadExecutor();
    private final Consumer<String> comment, status;
    private final String program;
    private final Consumer<String> operator;
    private final Consumer<ProgramInfo> onProgram;
    private final LinkedHashSet<String> seen = new LinkedHashSet<>();
    private volatile boolean closed;
    private volatile WebSocket socket;
    private ScheduledFuture<?> heartbeat;
    LiveComments(String program, Consumer<String> comment, Consumer<String> status, Consumer<String> operator, Consumer<ProgramInfo> onProgram) {
        if (!program.matches("lv[0-9]{1,14}")) throw new IllegalArgumentException("lv 番組番号を入力してください");
        this.operator = operator; this.onProgram = onProgram; this.program = program; this.comment = comment; this.status = status;
    }
    private static final long LIMIT = TimeUnit.MINUTES.toMillis(30);
    private volatile long waitingSince = android.os.SystemClock.elapsedRealtime();
    private volatile boolean terminal,confirmedOnAir;
    private volatile String stage = "番組ページ";
    private ScheduledFuture<?> watchdog;

    void start() { control.execute(this::connect); }

    private void finish(String message) {
        terminal = true;
        status.accept(message);
        close();
    }

    private synchronized void retry() {
        if (closed || terminal) return;
        if(!confirmedOnAir){finish("配信状態未確認・読み上げ停止");return;}
        if (heartbeat != null) heartbeat.cancel(false);
        if (watchdog != null) watchdog.cancel(false);
        socket = null;
        long now = android.os.SystemClock.elapsedRealtime();
        if (waitingSince == 0) waitingSince = now;
        if (now - waitingSince >= LIMIT) {
            finish("待機期限終了（30分）• 再度開始してください");
            return;
        }
        status.accept(stage + " • 15秒後に再確認");
        try { control.schedule(this::connect, 15, TimeUnit.SECONDS); }
        catch (RejectedExecutionException ignored) {}
    }

    private void connect() {
        if (closed || terminal) return;
        stage = "番組ページ取得失敗";
        String base = BuildConfig.LOCAL_FIXTURE ? "http://127.0.0.1:18753/watch/" : "https://live.nicovideo.jp/watch/";
        Request request = new Request.Builder().url(base + program).cacheControl(CacheControl.FORCE_NETWORK).build();
        try (Response r = http.newCall(request).execute()) {
            if (r.code() == 401 || r.code() == 403) {
                finish("匿名視聴不可（HTTP " + r.code() + "）");
                return;
            }
            if (!r.isSuccessful()) {
                stage = "番組ページ HTTP " + r.code();
                retry();
                return;
            }
            stage = "番組情報の解析失敗";
            Matcher m = Pattern.compile("<script[^>]*id=\"embedded-data\"[^>]*data-props=\"([^\"]+)\"").matcher(r.body().string());
            if (!m.find()) { retry(); return; }
            JSONObject config = new JSONObject(Html.fromHtml(m.group(1), Html.FROM_HTML_MODE_LEGACY).toString());
            String state = config.getJSONObject("program").optString("status");
            if(!closed)onProgram.accept(ProgramInfo.nico(program,config));
            if ("ENDED".equals(state) || "CLOSED".equals(state)) {
                finish("番組終了");
                return;
            }
            JSONObject site = config.optJSONObject("site");
            JSONObject relive = site == null ? null : site.optJSONObject("relive");
            String url = relive == null ? "" : relive.optString("webSocketUrl","");
            boolean available = BuildConfig.LOCAL_FIXTURE ? url.startsWith("ws://127.0.0.1:18753/") : url.startsWith("wss://");
            if (!"ON_AIR".equals(state)) {finish("配信未開始・読み上げ停止");return;}
            confirmedOnAir=true;
            if (!available) {
                stage = "ON_AIR".equals(state) ? "放送中 • 匿名接続先未取得" : "番組開始待ち";
                retry();
                return;
            }
            stage = "視聴接続失敗";
            status.accept("放送中 • 視聴サーバーに接続中");
            if (closed) return;
            socket = http.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
                public void onOpen(WebSocket ws, Response response) {
                    if (closed) { ws.cancel(); return; }
                    stage = "NDGR接続先未取得";
                    status.accept("視聴接続済み • NDGR接続先待ち");
                    watchdog = control.schedule(() -> {
                        if (ws == socket && waitingSince != 0) ws.cancel();
                    }, 45, TimeUnit.SECONDS);
                    ws.send("{\"type\":\"startWatching\",\"data\":{\"room\":{\"protocol\":\"webSocket\",\"commentable\":false},\"reconnect\":false}}");
                }
                public void onMessage(WebSocket ws, String text) {
                    if (closed || ws != socket) return;
                    try {
                        JSONObject msg = new JSONObject(text);
                        switch (msg.getString("type")) {
                            case "ping": ws.send("{\"type\":\"pong\"}"); break;
                            case "seat":
                                control.execute(() -> {
                                    if (heartbeat != null) heartbeat.cancel(false);
                                    heartbeat = control.scheduleWithFixedDelay(() -> ws.send("{\"type\":\"keepSeat\"}"), 0,
                                        Math.max(1,msg.optJSONObject("data").optInt("keepIntervalSec",30)),TimeUnit.SECONDS);
                                }); break;
                            case "messageServer":
                                String uri = msg.getJSONObject("data").getString("viewUri");
                                stage = "NDGR接続失敗"; status.accept("NDGR接続中");
                                edges.execute(() -> readView(ws, uri)); break;
                            case "error":
                            case "disconnect":
                                JSONObject data = msg.optJSONObject("data");
                                String reason = data == null ? "" : data.optString("reason",data.optString("code"));
                                if ("END_PROGRAM".equals(reason)) { finish("番組終了"); return; }
                                if (Arrays.asList("NOT_LOGGED_IN","NO_PERMISSION","NEED_LOGIN","FORBIDDEN").contains(reason)) {
                                    finish("匿名視聴不可"); return;
                                }
                                stage = "視聴接続中断";
                                ws.cancel(); break;
                        }
                    } catch (Exception e) { status.accept("コメント接続情報を読み取れません"); }
                }
                public void onFailure(WebSocket ws, Throwable error, Response response) {
                    if (!closed) Log.i("NicoReader", "Public watch connection failed: " +
                        (response == null ? error.getClass().getSimpleName() : response.code()));
                    retry();
                }
                public void onClosed(WebSocket ws, int code, String reason) { retry(); }
            });
        } catch (Exception e) { android.util.Log.d("NicoEdge","page "+e.getClass().getSimpleName()); retry(); }
    }
    private void readView(WebSocket ws, String uri) {
        String cursor = "now";
        try {
            while (!closed && ws == socket) {
                HttpUrl next = Objects.requireNonNull(HttpUrl.parse(uri)).newBuilder().setQueryParameter("at",cursor).build();
                String last = cursor;
                try (Response r = http.newCall(new Request.Builder().url(next).build()).execute()) {
                    if (!r.isSuccessful()) throw new IOException("view " + r.code());
                    InputStream in = r.body().byteStream(); byte[] entry;
                    while (!closed && ws == socket && (entry = frame(in)) != null) {
                        byte[] segment = field(entry,1), nextCursor = field(entry,4);
                        if (segment != null && ws == socket) readSegment(ws, string(field(segment,3)));
                        if (nextCursor != null) {
                            ByteArrayInputStream c = new ByteArrayInputStream(nextCursor);
                            if (number(c) == 8) cursor = Long.toString(number(c));
                        }
                    }
                }
                if (cursor.equals(last)) throw new IOException("cursor");
            }
        } catch (Exception e) {
            if (!closed) {
                Log.i("NicoReader", "NDGR view/segment failed: " + e.getClass().getSimpleName());
                ws.cancel();
            }
        }
    }
    private void readSegment(WebSocket ws, String uri) throws IOException {
        try (Response r = http.newCall(new Request.Builder().url(uri).build()).execute()) {
            if (!r.isSuccessful()) throw new IOException("segment " + r.code());
            if (closed || ws != socket) return;
            if (waitingSince != 0) {
                waitingSince = 0;
                status.accept("NDGR接続済み");
            }
            stage = "NDGR通信中断";
            byte[] msg; InputStream in = r.body().byteStream();
            while (!closed && ws == socket && (msg = frame(in)) != null) {
                byte[] payload = field(msg,2), meta = field(msg,1);
                if (meta == null) continue;
                String id = string(field(meta,1));
                if (id.isEmpty() || seen.contains(id)) continue;
                byte[] chat = payload == null ? null : field(payload,1);
                if (chat == null && payload != null) chat = field(payload,20);
                String value = chat == null ? "" : string(field(chat,1));
                boolean isOperator = value.trim().isEmpty();
                if (isOperator) {
                    // ChunkedMessage.state / marquee / display / operator_comment / content
                    byte[] state = field(msg,4);
                    byte[] marquee = state == null ? null : field(state,4);
                    byte[] display = marquee == null ? null : field(marquee,1);
                    byte[] post = display == null ? null : field(display,1);
                    if (post == null) continue;
                    value = string(field(post,1));
                    if (value.trim().isEmpty() || value.startsWith("/")) continue;
                }
                // Only accepted posts enter the cache. Keep IDs through socket reconnects.
                seen.add(id);
                if (seen.size() > 65536) seen.remove(seen.iterator().next());
                if (isOperator) operator.accept(value);
                else comment.accept(value);
            }
        }
    }
    private static String string(byte[] b) { return b == null ? "" : new String(b,StandardCharsets.UTF_8); }
    private static long number(InputStream in) throws IOException {
        long result = 0;
        for(int n=0;n<64;n+=7) {
            int b=in.read(); if(b<0) throw new EOFException();
            result |= (long)(b & 127) << n; if((b&128)==0) return result;
        }
        throw new IOException("varint");
    }
    private static byte[] frame(InputStream input) throws IOException {
        PushbackInputStream in = new PushbackInputStream(input);
        int first=in.read(); if(first<0) return null; in.unread(first);
        long n=number(in); if(n<0 || n>1048576) throw new IOException("frame size");
        byte[] bytes=new byte[(int)n]; new DataInputStream(in).readFully(bytes); return bytes;
    }
    private static byte[] field(byte[] bytes,int wanted) throws IOException {
        ByteArrayInputStream in=new ByteArrayInputStream(bytes);
        while(in.available()>0) {
            long key=number(in), len;
            switch((int)(key&7)) {
                case 0: number(in); continue;
                case 1: len=8; break;
                case 5: len=4; break;
                case 2:
                    len=number(in);
                    if(len<0 || len>in.available()) throw new IOException("field size");
                    if((key>>>3)==wanted) {
                        byte[] value=new byte[(int)len]; new DataInputStream(in).readFully(value); return value;
                    }
                    break;
                default: throw new IOException("wire type");
            }
            if(in.skip(len)!=len) throw new EOFException();
        }
        return null;
    }
    public void close() {
        closed=true;
        control.shutdownNow();
        edges.shutdownNow();
        Thread cleanup = new Thread(() -> {
            WebSocket current = socket;
            if (current != null) current.cancel();
            http.dispatcher().cancelAll();
            http.connectionPool().evictAll();
        }, "ndgr-cleanup");
        cleanup.start();
    }
}