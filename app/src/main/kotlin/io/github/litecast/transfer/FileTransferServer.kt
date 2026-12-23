package io.github.litecast.transfer

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Short-lived, capability-token-gated LAN uploader. Only accepts raw POST bodies at its
 * randomly generated URL; no directory browsing, download, remote install or shell access.
 */
internal class FileTransferServer private constructor(
    private val socket: ServerSocket,
    val url: String,
    private val path: String,
    private val directory: File,
    private val chinese: Boolean,
    private val onReceived: (File) -> Unit,
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val clients = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<Socket, Boolean>())
    private val workers = java.util.concurrent.Executors.newFixedThreadPool(8)
    private class Upload(val name: String, val total: Long, val part: File) {
        @Volatile var last = System.nanoTime()
        @Volatile var writing = false
        @Volatile var done = false
    }
    private val sessions = LinkedHashMap<String,Upload>()
    @Volatile var progress = ""
        private set
    private val keep = ThreadLocal<Boolean>()
    @Volatile private var activity = System.nanoTime()
    fun idleExpired() = synchronized(sessions) {
        sessions.values.none { it.writing } && System.nanoTime() - activity >= 1_800_000_000_000L
    }
    private val worker = Thread(::acceptLoop, "LiteCast-Transfer").apply { isDaemon = true; start() }

    private fun acceptLoop() {
        while (!closed.get()) {
            val client = try { socket.accept() } catch (_: Exception) { break }
            if (closed.get() || clients.size >= 8) {
                runCatching { client.close() }
                continue
            }
            clients.add(client)
            try {
                workers.execute {
                    try {
                        client.use { if (!closed.get()) handle(it) }
                    } catch (_: Exception) {
                        // Aborted connections never commit partial chunks.
                    } finally {
                        clients.remove(client)
                        keep.remove()
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                clients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun handle(client: Socket) {
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
        while (!closed.get()) {
            client.soTimeout = 5000
            keep.set(false)
            handleRequest(client,input)
            if (keep.get() != true) return
        }
    }

    private fun handleRequest(client: Socket, input: BufferedInputStream) {
        val request = line(input, 4096).split(' ')
        if (request.size != 3) return
        val headers = mutableMapOf<String, String>()
        var ended = false
        repeat(64) {
            if (!ended) {
                val header = line(input, 8192)
                if (header.isEmpty()) ended = true else {
                    val separator = header.indexOf(':')
                    if (separator <= 0) throw IllegalArgumentException("Invalid header")
                    val key = header.substring(0, separator).trim().lowercase(java.util.Locale.ROOT)
                    if (headers.containsKey(key) && key == "content-length") throw IllegalArgumentException("Duplicate length")
                    headers[key] = header.substring(separator + 1).trim()
                }
            }
        }
        if (!ended) return respond(client, 400, "Bad request")
        val target = request[1]
        val route = target.substringBefore('?')
        when {
            request[0] == "GET" && route == path -> respond(client, 200, page(), "text/html; charset=utf-8")
            request[0] == "POST" && route == "$path/upload" -> {
                if (headers.containsKey("transfer-encoding")) return respond(client, 400, "Unsupported transfer encoding")
                val size = headers["content-length"]?.toLongOrNull()
                    ?: return respond(client, 411, "Length required")
                if (size > MAX_BYTES) return respond(client,413,"300 MB")
                val id = headers["x-upload-id"] ?: UUID.randomUUID().toString()
                val offset = (headers["x-offset"] ?: "0").toLongOrNull() ?: -1L
                val total = (headers["x-total"] ?: size.toString()).toLongOrNull() ?: -1L
                if (total > MAX_BYTES) return respond(client,413,"300 MB")
                if (!id.matches(Regex("[a-zA-Z0-9-]{1,64}")) || offset < 0 || size <= 0 ||
                    total < size || offset > total - size) return respond(client, 400, "Bad size")
                val query = target.substringAfter('?', "")
                if (!query.startsWith("name=")) return respond(client, 400, "Missing file name")
                val name = safeName(URLDecoder.decode(query.removePrefix("name="), "UTF-8"))
                val ext = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
                if (ext in setOf("exe","bat","cmd","ps1","sh","com","msi"))
                    return respond(client, 415, "Not media")
                client.soTimeout = 12000
                // Receive browser-sized chunks before locking. Stalled sockets cannot
                // block a retry or change the committed offset.
                if (headers["expect"].equals("100-continue",true))
                    client.getOutputStream().write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
                val staged = if (size <= 512*1024) ByteArray(size.toInt()).also {
                    java.io.DataInputStream(input).readFully(it)
                } else null
                val payload = staged?.inputStream() ?: input
                activity = System.nanoTime()
                val entry = synchronized(sessions) {
                    val stale = sessions.entries.iterator()
                    while (stale.hasNext()) {
                        val other = stale.next().value
                        if (!other.writing && activity - other.last > 600_000_000_000L) {
                            other.part.delete()
                            stale.remove()
                        }
                    }
                    if (offset != 0L && id !in sessions) return respond(client,409,"Restart")
                    sessions[id] ?: run {
                        if (sessions.values.count { !it.done } >= 8) {
                            val oldest = sessions.entries.firstOrNull { !it.value.done && !it.value.writing && activity-it.value.last > 30_000_000_000L }
                                ?: return respond(client,429,"Busy")
                            oldest.value.part.delete()
                            sessions.remove(oldest.key)
                        }
                        if (sessions.size >= 128) sessions.entries.firstOrNull { it.value.done }?.let { sessions.remove(it.key) }
                        Upload(name,total,File(directory,".${UUID.randomUUID()}.part")).also { sessions[id] = it }
                    }
                }
                val saved = synchronized(entry) {
                    if (closed.get()) return
                    if (entry.name != name || entry.total != total) return respond(client,409,"Restart")
                    val part = entry.part
                    val committed = if (entry.done) total else part.length()
                    if (offset > committed || (offset < committed && offset + size > committed))
                        return respond(client,409,"Restart")
                    if (offset == committed && total - committed > directory.usableSpace - RESERVE_BYTES) {
                        synchronized(sessions) { sessions.remove(id) }
                        part.delete()
                        return respond(client,507,"Storage full")
                    }
                    entry.writing = true
                    try {
                        val buf = ByteArray(65536)
                        var left = size
                        val output = if (offset == committed) java.io.FileOutputStream(part,true) else null
                        try {
                            output.use {
                                while (left > 0L) {
                                    val n = payload.read(buf,0,minOf(buf.size.toLong(),left).toInt())
                                    if (n <= 0 || closed.get()) return
                                    it?.write(buf,0,n)
                                    left -= n
                                }
                            }
                        } finally {
                            if (left != 0L && output != null && !closed.get())
                                java.io.RandomAccessFile(part,"rw").use { it.setLength(committed) }
                        }
                        keep.set(request[2] == "HTTP/1.1" && !headers["connection"].equals("close",true))
                        if (offset == committed && offset + size < total)
                            progress = "$name · ${(offset+size)*100/total}%"
                        if (offset < committed || offset + size < total) return respond(client,200,"OK")
                        synchronized(sessions) {
                            val file = uniqueFile(directory,name)
                            if (closed.get() || !part.renameTo(file)) {
                                sessions.remove(id)
                                part.delete()
                                return respond(client,500,"Save failed")
                            }
                            entry.done = true
                            progress = "$name · 100%"
                            file
                        }
                    } finally {
                        entry.last = System.nanoTime()
                        activity = entry.last
                        entry.writing = false
                        if (closed.get()) part.delete()
                    }
                }
                try { respond(client,200,"OK") } finally { if (!closed.get()) onReceived(saved) }
            }
            else -> respond(client, 404, "Not found")
        }
    }


    private fun page(): String {
        val title = if (chinese) "Home Cast · 文件传输助手" else "Home Cast · File transfer"
        val hint = if (chinese) "单个文件最大 300 MB。上传时请保持此页面打开。请勿上传不可信安装包。" else "Up to 300 MB per file. Keep this page open. Only send trusted APKs."
        val choose = if (chinese) "开始上传" else "Upload"
        val success = if (chinese) "已接收" else "Received"
        val error = if (chinese) "传输失败" else "Upload failed"
        return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>$title</title>
<style>body{font:16px system-ui;background:#091322;color:#f2f7ff;max-width:600px;margin:36px auto;padding:20px}h1{font-size:25px}
p{line-height:1.6;color:#c5d5e8}section{background:#14243a;border:1px solid #354e6a;padding:20px;border-radius:16px}input,button{display:block;max-width:100%;margin:16px 0;font:inherit}button{border:0;border-radius:12px;background:#b4e3ff;color:#091322;padding:12px 18px}progress{width:100%}#status{overflow-wrap:anywhere}</style></head>
<body><h1>$title</h1><p>$hint</p><section><div id="pick"></div><p id="selection"></p><button id="send" disabled>$choose</button><progress id="progress" max="100" value="0"></progress><p id="status" role="status"></p></section>
<script>
const zh=$chinese, tr=(a,b)=>zh?a:b, b=document.getElementById('send'),s=document.getElementById('status'),p=document.getElementById('progress');
let files=[];
const inputs=[];
for(const [label,accept] of [[tr('选择视频','Videos'),'video/*'],[tr('选择照片','Photos'),'image/*'],[tr('所有文件（含其他视频格式）','All files / other videos'),'']]){
 const l=document.createElement('label'),f=document.createElement('input');
 l.textContent=label;f.type='file';f.multiple=true;if(accept)f.accept=accept;
 f.onchange=()=>{files=Array.from(f.files);queue=[];b.textContent="$choose";inputs.forEach(t=>{if(t!==f)t.value=''});b.disabled=!files.length;
 document.getElementById('selection').textContent=files.map(x=>x.name).join(' · ');s.textContent='';p.value=0};
 inputs.push(f);l.appendChild(f);document.getElementById('pick').appendChild(l)
}
let queue=[];
function readPart(blob){
 return new Promise((resolve,reject)=>{
 const message=tr('无法读取，请先将原文件下载到手机再选择','Save this file locally before selecting it');
 const timer=setTimeout(()=>reject(message),20000);
 const done=v=>{clearTimeout(timer);resolve(v)},failed=()=>{clearTimeout(timer);reject(message)};
 if(blob.arrayBuffer)blob.arrayBuffer().then(done,failed);
 else {const reader=new FileReader();reader.onload=()=>done(reader.result);reader.onerror=failed;reader.readAsArrayBuffer(blob)}
 })
}
const errors={413:tr('单个文件不能超过 300 MB','Maximum 300 MB per file'),429:tr('正在接收其他文件，请稍后点继续上传','Receiver busy, resume shortly'),409:tr('传输冲突，请稍后继续','Busy, retry shortly'),415:tr('不支持此类程序文件','Unsupported executable'),507:tr('电视存储空间不足，请清理后继续','Free up TV storage and resume'),404:tr('请重新扫码','Scan again')};
function sendPart(job,part){
 return new Promise((resolve,reject)=>{
 const x=new XMLHttpRequest(),file=job.file,off=job.off;
 x.open('POST',location.pathname+'/upload?name='+encodeURIComponent(file.name||'video'));
 x.setRequestHeader('X-Upload-Id',job.id);x.setRequestHeader('X-Offset',String(off));x.setRequestHeader('X-Total',String(file.size));
 let timer;
 function watch(){clearTimeout(timer);timer=setTimeout(()=>{reject(0);x.abort()},9000)}
 function fail(){clearTimeout(timer);reject(0)}
 x.upload.onprogress=e=>{watch();p.value=Math.min(99.9,(off+e.loaded)*100/file.size);s.textContent=file.name+' · '+Math.floor(p.value)+'%'};
 x.onload=()=>{clearTimeout(timer);x.status===200?resolve():reject(x.status)};
 x.timeout=45000;x.onerror=x.ontimeout=x.onabort=fail;watch();x.send(part)
 })
}
b.onclick=async()=>{
 b.disabled=true;inputs.forEach(f=>f.disabled=true);
 if(!queue.length)queue=files.map(file=>({file,off:0,id:Date.now().toString(36)+Math.random().toString(36).slice(2)}));
 try{
 while(queue.length){
 const job=queue[0],file=job.file;
 if(file.size>300000000){queue.shift();throw errors[413]}
 if(!file.size){queue.shift();throw tr('文件为空或尚未下载到手机','Empty file or cloud item')}
 while(job.off<file.size){
 const piece=file.slice(job.off,job.off+(job.step||131072));
 s.textContent=file.name+' · '+Math.floor(job.off*100/file.size)+'%';
 const part=await readPart(piece);
 let started=Date.now();
 for(let i=0;;i++){
 try{started=Date.now();await sendPart(job,part);break}
 catch(code){
 if((code===409||code===507)&&job.off){job.off=0;job.id=Date.now().toString(36)+Math.random().toString(36).slice(2);throw errors[code]}
 if(errors[code]||i>=5)throw errors[code]||tr('连接中断，恢复网络后点继续上传','Connection lost. Resume when online.');
 s.textContent=tr('正在重试','Retrying')+' '+(i+1)+'/5 · '+Math.floor(job.off*100/file.size)+'%';
 await new Promise(r=>setTimeout(r,Math.min(2500,300*Math.pow(2,i))))
 }}
 const elapsed=Date.now()-started;
 job.step=elapsed<400?Math.min(524288,(job.step||131072)*2):elapsed>1400?65536:(job.step||131072);
 job.off+=piece.size;p.value=100*job.off/file.size;
 }
 queue.shift();s.textContent='$success · '+file.name
 }
 }catch(e){s.textContent='$error · '+e}
 finally{inputs.forEach(f=>f.disabled=false);b.disabled=false;b.textContent=queue.length?tr('继续上传','Resume'):'$choose'}
};
</script></body></html>"""
    }

    private fun respond(client: Socket, code: Int, body: String, type: String = "text/plain; charset=utf-8") {
        if (code != 200) keep.set(false)
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nCross-Origin-Resource-Policy: same-origin\r\nConnection: ${if (keep.get() == true && code == 200) "keep-alive" else "close"}\r\n\r\n"
        client.getOutputStream().apply { write(header.toByteArray(Charsets.US_ASCII)); write(bytes); flush() }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        clients.forEach { runCatching { it.close() } }
        workers.shutdownNow()
        synchronized(sessions) { sessions.values.forEach { it.part.delete() } }
    }

    companion object {
        const val MAX_BYTES = 300_000_000L
        private const val RESERVE_BYTES = 64L * 1024 * 1024
        private fun line(input: BufferedInputStream, limit: Int): String {
            val builder = StringBuilder()
            repeat(limit) {
                val next = input.read()
                if (next == -1) throw IllegalArgumentException("Truncated header")
                if (next == 10) return builder.toString()
                if (next != 13) builder.append(next.toChar())
            }
            throw IllegalArgumentException("Header too long")
        }
        internal fun safeName(value: String): String {
            val safe = value.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }
                .trim().trimStart('.')
            val base = safe.substringBeforeLast('.', safe).take(48).ifBlank { "received" }
            val ext = safe.substringAfterLast('.', "").take(12)
            return if (ext.isEmpty()) base else "$base.$ext"
        }
        private fun uniqueFile(dir: File, name: String): File {
            val target = File(dir, name)
            return if (!target.exists()) target else File(dir, "${UUID.randomUUID().toString().take(8)}-$name")
        }
        fun start(ip: String, directory: File, chinese: Boolean, onReceived: (File) -> Unit): FileTransferServer {
            check(directory.isDirectory || directory.mkdirs())
            val token = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
            val server = ServerSocket()
            try {
                server.bind(InetSocketAddress(InetAddress.getByName(ip), 0), 4)
                val path = "/transfer/$token"
                return FileTransferServer(server, "http://$ip:${server.localPort}$path", path, directory, chinese, onReceived)
            } catch (error: Exception) {
                server.close()
                throw error
            }
        }
    }
}
