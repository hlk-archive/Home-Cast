/*
 * Home Cast (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 */
package io.github.litecast.transfer

import java.io.*
import java.net.*
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Token-scoped, write-only LAN receiver. All files are stored as data. */
internal class FileTransferServer private constructor(
    private val socket: ServerSocket,
    val url: String,
    private val path: String,
    private val directory: File,
    private val chinese: Boolean,
    private val onReceived: (File) -> Unit,
    private val onOpen: (File) -> Unit,
) : Closeable {
    private class Problem(val code: Int, message: String) : IOException(message)
    private class Upload(val name: String, val total: Long, val part: File) {
        var offset = 0L
        var file: File? = null
        var opened = false
        var touched = System.nanoTime()
    }
    private data class Reply(val code: Int, val body: String)
    private val closed = AtomicBoolean(false)
    private val clients = java.util.Collections.newSetFromMap(ConcurrentHashMap<Socket,Boolean>())
    private val workers = Executors.newFixedThreadPool(12)
    private val sessions = LinkedHashMap<String, Upload>()
    private val lock = Any()
    private val activeBodies = AtomicInteger()
    @Volatile private var activity = System.nanoTime()
    @Volatile var progress = ""
        private set
    private val worker = Thread(::acceptLoop, "HomeCast-Transfer").apply { isDaemon = true; start() }

    fun idleExpired() = activeBodies.get() == 0 && System.nanoTime() - activity > 1_800_000_000_000L

    private fun acceptLoop() {
        while (!closed.get()) {
            val client = try { socket.accept() } catch (_: IOException) { break }
            if (closed.get() || clients.size >= 12) {
                runCatching { client.close() }
                continue
            }
            clients.add(client)
            try {
                workers.execute {
                    try { client.use { if (!closed.get()) handle(it) } }
                    catch (_: Exception) { /* network loss, client can resume */ }
                    finally { clients.remove(client) }
                }
            } catch (_: Exception) {
                clients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun handle(client: Socket) {
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
        while (!closed.get()) {
            client.soTimeout = 8_000
            val request = line(input, 8192).split(' ')
            if (request.size != 3) return
            val headers = readHeaders(input)
            val target = request[1]
            val route = target.substringBefore('?').trimEnd('/')
            if (route != path && route !in listOf("$path/upload", "$path/status", "$path/form", "$path/finish")) {
                respond(client, 404, "Not found")
                return
            }
            activity = System.nanoTime()
            val keep = request[2] == "HTTP/1.1" && !headers["connection"].equals("close", true)
            try {
                when {
                    request[0] == "GET" && route == path -> respond(client, 200, page(), "text/html; charset=utf-8", keep)
                    request[0] == "GET" && route == "$path/status" -> {
                        val q = query(target)
                        val reply = status(q["id"], q["name"], q["total"])
                        respond(client, reply.code, reply.body, keep = keep)
                        if (reply.code != 200) return
                    }
                    request[0] == "POST" && route == "$path/upload" -> {
                        val reply = withBody(client, headers, input) { body ->
                            upload(query(target), headers, body)
                        }
                        respond(client, reply.code, reply.body, keep = keep)
                        if (reply.code != 200) return
                    }
                    request[0] == "POST" && route == "$path/form" -> {
                        val saved = withBody(client, headers, input) { body ->
                            multipart(headers, body)
                        }
                        runCatching { onReceived(saved) }
                        try {
                            respond(client, 200, resultPage(saved.name), "text/html; charset=utf-8")
                        } finally { if (canOpen()) runCatching { onOpen(saved) } }
                        return
                    }
                    request[0] == "POST" && route == "$path/finish" -> {
                        if ((headers["content-length"] ?: "0") != "0" || headers.containsKey("transfer-encoding"))
                            throw Problem(400, "Unexpected body")
                        val q = query(target)
                        val file = synchronized(lock) {
                            val entry = sessions[q["id"]]
                            if (entry == null || entry.opened || entry.file?.isFile != true) null else {
                                entry.opened = true
                                entry.file
                            }
                        }
                        try { respond(client, 200, "OK", keep = keep) }
                        finally { if (file != null && canOpen()) runCatching { onOpen(file) } }
                    }
                    else -> { respond(client, 405, "Method not allowed"); return }
                }
                if (!keep) return
            } catch (e: Problem) {
                progress = if (chinese) "接收失败 · ${e.message}" else "Transfer error · ${e.message}"
                if (route == "$path/form") respond(client,e.code,resultPage(null,e.message), "text/html; charset=utf-8")
                else respond(client,e.code,e.message ?: "Transfer error")
                return
            } catch (_: SocketTimeoutException) {
                progress = if (chinese) "连接超时，可以继续上传" else "Connection timed out; resume upload"
                runCatching { respond(client,408,"Timeout") }
                return
            } catch (_: IOException) {
                if (!closed.get()) progress = if (chinese) "连接中断或写入失败，可以继续上传" else "Connection or write interrupted; resume upload"
                runCatching { respond(client,500,"Connection or storage I/O error") }
                return
            }
        }
    }

    private fun canOpen():Boolean = !closed.get() && activeBodies.get()==0 && synchronized(lock) {
        sessions.values.none { it.file==null && System.nanoTime()-it.touched<20_000_000_000L }
    }

    private fun readHeaders(input: InputStream): Map<String,String> {
        val headers = linkedMapOf<String,String>()
        repeat(64) {
            val h = line(input,8192)
            if (h.isEmpty()) return headers
            val i = h.indexOf(':')
            if (i <= 0) throw Problem(400,"Invalid header")
            val key = h.substring(0,i).trim().lowercase(Locale.ROOT)
            if (headers.containsKey(key) && key in listOf("content-length","transfer-encoding"))
                throw Problem(400,"Duplicate framing header")
            headers[key] = h.substring(i+1).trim()
        }
        throw Problem(400,"Too many headers")
    }

    private fun query(target: String): Map<String,String> = try {
        target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
            URLDecoder.decode(it.substringBefore('='),"UTF-8") to URLDecoder.decode(it.substringAfter('='),"UTF-8")
        }
    } catch (_: IllegalArgumentException) { throw Problem(400,"Invalid URL") }

    private fun <T> withBody(client: Socket, headers: Map<String,String>, input: InputStream, action: (Body)->T): T {
        val encoding = headers["transfer-encoding"]
        val contentLength = headers["content-length"]?.toLongOrNull()
        if (encoding != null && (!encoding.equals("chunked",true) || headers.containsKey("content-length")))
            throw Problem(400,"Invalid HTTP framing")
        if (encoding == null && (contentLength == null || contentLength < 0)) throw Problem(411,"Length required")
        if (contentLength != null && contentLength > MAX_BYTES+65536) throw Problem(413,"300 MB")
        if (headers["expect"].equals("100-continue",true)) {
            client.getOutputStream().write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
            client.getOutputStream().flush()
        }
        client.soTimeout = 90_000
        activeBodies.incrementAndGet()
        try { return action(Body(input,contentLength)) }
        finally { activeBodies.decrementAndGet(); activity=System.nanoTime() }
    }

    /** Bounded body, including proper HTTP/1.1 chunked decoding. */
    private class Body(val input: InputStream, val length: Long?) : InputStream() {
        private var left=length ?: 0L
        private var needTerminator=false
        private var eof=false
        private var seen=0L
        override fun read(): Int {
            val one=ByteArray(1)
            return if(read(one,0,1)<0) -1 else one[0].toInt() and 255
        }
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(len==0) return 0
            if(eof) return -1
            if (length==null && left==0L) {
                if(needTerminator && line(input,2)!="") throw Problem(400,"Invalid chunk delimiter")
                val header=line(input,256).substringBefore(';').trim()
                left=header.toLongOrNull(16) ?: throw Problem(400,"Invalid chunk size")
                if(left<0 || left>MAX_BYTES+65536-seen) throw Problem(413,"300 MB")
                if(left==0L) {
                    repeat(64) {
                        if(line(input,8192).isEmpty()) { eof=true; return -1 }
                    }
                    throw Problem(400,"Too many trailers")
                }
                needTerminator=true
            }
            if(left==0L) { eof=true; return -1 }
            val count=input.read(b,off,minOf(len.toLong(),left).toInt())
            if(count<0) throw EOFException("Truncated body")
            left-=count
            seen+=count
            if(seen>MAX_BYTES+65536) throw Problem(413,"300 MB")
            return count
        }
    }

    private fun validId(id:String?) = id!=null && id.matches(Regex("[A-Za-z0-9-]{1,64}"))
    private fun status(id:String?, original:String?, total:String?):Reply {
        if(!validId(id) || original==null) return Reply(400,"Invalid upload")
        val size=total?.toLongOrNull() ?: return Reply(400,"Invalid size")
        if(size !in 0..MAX_BYTES) return Reply(413,"300 MB")
        val name=safeName(original)
        return synchronized(lock) {
            val e=sessions[id]
            if(e==null) Reply(200,"0 0")
            else if(e.name!=name || e.total!=size) Reply(409,"Conflict")
            else { e.touched=System.nanoTime(); Reply(200,"${e.offset} ${if(e.file!=null) 1 else 0}") }
        }
    }

    private fun prune() {
        val now=System.nanoTime()
        val it=sessions.entries.iterator()
        while(it.hasNext()) {
            val e=it.next().value
            if(now-e.touched>1_800_000_000_000L) {
                e.part.delete()
                it.remove()
            }
        }
        if (sessions.size>=256) sessions.entries.firstOrNull { it.value.file!=null }?.let { sessions.remove(it.key) }
    }

    private fun upload(q:Map<String,String>, h:Map<String,String>, body:Body):Reply {
        val original=q["name"] ?: throw Problem(400,"Missing file name")
        val name=safeName(original)
        val id=h["x-upload-id"] ?: UUID.randomUUID().toString()
        val off=(h["x-offset"] ?: "0").toLongOrNull() ?: throw Problem(400,"Invalid offset")
        val total=(h["x-total"] ?: body.length?.toString())?.toLongOrNull() 
        if(!validId(id) || off<0 || total!=null && (total<0 || off>total)) throw Problem(400,"Invalid upload")
        if(total!=null && total>MAX_BYTES) throw Problem(413,"300 MB")
        val staged=temporary()
        try {
            val limit=if(total==null) MAX_BYTES else total-off
            val memory=if(body.length!=null && body.length<=2*1024*1024) {
                if(body.length>limit) throw Problem(413,"File exceeds limit")
                ByteArray(body.length.toInt()).also { DataInputStream(body).readFully(it) }
            } else null
            val count=memory?.size?.toLong() ?: writeBody(body,staged,limit,name,off,total)
            val size=total ?: count
            if(count==0L && size!=0L || off+count>size) throw Problem(400,"Invalid segment")
            var saved:File?=null
            val reply=synchronized(lock) {
                if(closed.get()) throw IOException("Closed")
                prune()
                val e=sessions[id] ?: run {
                    if(off!=0L) return@synchronized Reply(409,"0 0")
                    if(sessions.size>=256 || sessions.values.count { it.file==null }>=32) return@synchronized Reply(429,"Busy")
                    Upload(name,size,temporary()).also { sessions[id]=it }
                }
                e.touched=System.nanoTime()
                if(e.name!=name || e.total!=size) return@synchronized Reply(409,"Conflict")
                if(e.file!=null || off!=e.offset) return@synchronized Reply(if(off+count<=e.offset) 200 else 409,"${e.offset} ${if(e.file!=null) 1 else 0}")
                if(memory==null && off==0L && count==size) {
                    val destination=uniqueFile(directory,name)
                    if(!staged.renameTo(destination)) throw Problem(507,"Save failed")
                    e.part.delete()
                    e.offset=count
                    e.file=destination
                    saved=destination
                } else {
                    if(count>directory.usableSpace-RESERVE_BYTES) throw Problem(507,"Storage full")
                    try {
                        FileOutputStream(e.part,true).use { out ->
                            if(memory!=null) out.write(memory) else staged.inputStream().use { it.copyTo(out,64*1024) }
                        }
                    } catch (ex: IOException) {
                        runCatching { RandomAccessFile(e.part,"rw").use { it.setLength(e.offset) } }
                        throw Problem(507,"Storage write failed")
                    }
                    e.offset+=count
                    if(e.offset==size) {
                        val destination=uniqueFile(directory,name)
                        if(!e.part.renameTo(destination)) {
                            // Roll back the final segment so that the client can retry it.
                            RandomAccessFile(e.part,"rw").use { it.setLength(off) }
                            e.offset=off
                            throw Problem(507,"Save failed")
                        }
                        e.file=destination
                        saved=destination
                    }
                }
                progress="$name · ${if(size==0L) 100 else e.offset*100/size}%"
                Reply(200,"${e.offset} ${if(e.file!=null) 1 else 0}")
            }
            saved?.let { runCatching { onReceived(it) } }
            return reply
        } finally { staged.delete() }
    }

    private fun temporary() = File(directory,".hc-upload-${UUID.randomUUID()}.part")

    private fun writeBody(input:InputStream,file:File,limit:Long,name:String,off:Long=0,total:Long?=null):Long {
        var n=0L
        var report=0L
        val buffer=ByteArray(64*1024)
        FileOutputStream(file).use { output ->
            while(!closed.get()) {
                val len=input.read(buffer)
                if(len<0) break
                if(n+len>limit) throw Problem(413,"File exceeds limit")
                if(directory.usableSpace < RESERVE_BYTES+len) throw Problem(507,"Storage full")
                try { output.write(buffer,0,len) } catch (_: IOException) { throw Problem(507,"Storage write failed") }
                n+=len
                val now=System.nanoTime()
                if(now-report>200_000_000) {
                    progress=if(total!=null && total>0) "$name · ${(off+n)*100/total}%" else "$name · ${(off+n)/1024} KB"
                    report=now
                }
            }
            if(closed.get()) throw IOException("Closed")
        }
        return n
    }

    /** Native HTML form: exactly one file field and a closing multipart boundary. */
    private fun multipart(headers:Map<String,String>,body:Body):File {
        val type=headers["content-type"] ?: throw Problem(400,"Content type required")
        if(!type.substringBefore(';').trim().equals("multipart/form-data",true)) throw Problem(400,"Expected form")
        val boundary=type.split(';').drop(1).map { it.trim() }.firstOrNull { it.startsWith("boundary=",true) }
            ?.substringAfter('=')?.trim('"') ?: throw Problem(400,"Missing boundary")
        if(boundary.length !in 1..70 || boundary.any { it.code !in 33..126 }) throw Problem(400,"Invalid boundary")
        val input=BufferedInputStream(body,64*1024)
        if(line(input,256)!="--$boundary") throw Problem(400,"Invalid form")
        val disposition=readHeaders(input)["content-disposition"] ?: throw Problem(400,"Missing disposition")
        if(!disposition.startsWith("form-data",true)) throw Problem(400,"Invalid form")
        val extended=Regex("(?i)(?:^|;)\\s*filename\\*=UTF-8''([^;]+)").find(disposition)?.groupValues?.get(1)
        val ordinary=Regex("(?i)(?:^|;)\\s*filename=\"([^\"]*)\"").find(disposition)?.groupValues?.get(1)
        val original=if(extended!=null) URLDecoder.decode(extended,"UTF-8") else ordinary
            ?: throw Problem(400,"No file selected")
        if(original.isEmpty()) throw Problem(400,"No file selected")
        val name=safeName(original)
        val staged=temporary()
        try {
            // Write binary directly to disk with a bounded suffix, then verify and remove the
            // terminating boundary. No text conversion or whole-file buffering occurs.
            val delimiter="\r\n--$boundary--".toByteArray(Charsets.US_ASCII)
            val bytes=writeBody(input,staged,MAX_BYTES+delimiter.size+2L,name)
            RandomAccessFile(staged,"rw").use { f ->
                val tail=ByteArray(minOf(bytes,delimiter.size+2L).toInt())
                f.seek(bytes-tail.size)
                f.readFully(tail)
                val suffix=if(tail.size>=2 && tail[tail.size-2]==13.toByte() && tail.last()==10.toByte()) 2 else 0
                if(tail.size<delimiter.size+suffix ||
                    !tail.copyOfRange(tail.size-suffix-delimiter.size,tail.size-suffix).contentEquals(delimiter))
                    throw Problem(400,"Incomplete multipart file")
                val size=bytes-delimiter.size-suffix
                if(size>MAX_BYTES) throw Problem(413,"300 MB")
                f.setLength(size)
            }
            val destination=synchronized(lock) {
                if(closed.get()) throw IOException("Closed")
                uniqueFile(directory,name).also { if(!staged.renameTo(it)) throw Problem(507,"Save failed") }
            }
            progress="$name · 100%"
            return destination
        } finally { staged.delete() }
    }

    private fun escape(s:String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;")
    private fun resultPage(name:String?, error:String?=null):String {
        val message=if(name!=null) (if(chinese) "已接收 · " else "Received · ")+name
            else (if(chinese) "传输失败 · " else "Transfer failed · ")+(error ?: "")
        return """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Home Cast</title><style>body{font:18px system-ui;background:#091322;color:white;padding:28px}a{color:#a7deff}</style><h1>Home Cast</h1><p>${escape(message)}</p><a href="$path">${if(chinese) "返回上传页面" else "Back to upload"}</a>"""
    }

    private fun page():String = UploadPage.html(path,chinese,directory.usableSpace)

    private fun respond(client:Socket,code:Int,body:String,type:String="text/plain; charset=utf-8",keep:Boolean=false) {
        val bytes=body.toByteArray(Charsets.UTF_8)
        val header="HTTP/1.1 $code ${if(code==200) "OK" else "Error"}\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: ${if(keep && code==200) "keep-alive" else "close"}\r\n\r\n"
        client.getOutputStream().apply { write(header.toByteArray(Charsets.US_ASCII));write(bytes);flush() }
    }

    override fun close() {
        if(!closed.compareAndSet(false,true)) return
        runCatching { socket.close() }
        clients.forEach { runCatching { it.close() } }
        workers.shutdownNow()
        synchronized(lock) { sessions.values.forEach { it.part.delete() };sessions.clear() }
    }
    companion object {
        const val MAX_BYTES=300_000_000L
        private const val RESERVE_BYTES=8L*1024*1024
        private fun line(input:InputStream,limit:Int):String {
            val bytes=ByteArrayOutputStream()
            repeat(limit) {
                val n=input.read()
                if(n<0) throw EOFException("Truncated header")
                if(n==10) return String(bytes.toByteArray(),Charsets.UTF_8).trimEnd('\r')
                bytes.write(n)
            }
            throw Problem(400,"Header too long")
        }
        internal fun safeName(value:String):String {
            val clean=value.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }
                .trim().trimStart('.').ifBlank { "received" }
            if(clean.toByteArray(Charsets.UTF_8).size<=220) return clean
            val dot=clean.lastIndexOf('.')
            val suffix=if(dot>0 && clean.substring(dot).toByteArray(Charsets.UTF_8).size<=40) clean.substring(dot) else ""
            val base=if(suffix.isNotEmpty()) clean.substring(0,dot) else clean
            val out=StringBuilder()
            var used=suffix.toByteArray(Charsets.UTF_8).size
            var i=0
            while(i<base.length) {
                val cp=base.codePointAt(i)
                val ch=String(Character.toChars(cp))
                val n=ch.toByteArray(Charsets.UTF_8).size
                if(used+n>220) break
                out.append(ch);used+=n;i+=Character.charCount(cp)
            }
            return out.toString().ifBlank { "received" }+suffix
        }
        private fun uniqueFile(dir:File,name:String):File {
            var target=File(dir,name)
            while(target.exists()) target=File(dir,"${UUID.randomUUID().toString().take(8)}-$name")
            return target
        }
        fun start(ip:String,directory:File,chinese:Boolean,onReceived:(File)->Unit):FileTransferServer =
            start(ip,directory,chinese,onReceived,{})

        fun start(ip:String,directory:File,chinese:Boolean,onReceived:(File)->Unit,onOpen:(File)->Unit):FileTransferServer {
            check(directory.isDirectory || directory.mkdirs())
            // Previous QR sessions cannot be resumed after the listener is closed. Remove
            // abandoned temporary files from this and older versions, never user files.
            val abandoned=Regex("^\\.(?:hc-upload-)?[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}\\.part$")
            directory.listFiles()?.filter { it.isFile && abandoned.matches(it.name) }?.forEach { it.delete() }
            val token=ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
            val server=ServerSocket()
            try {
                server.reuseAddress=true
                server.bind(InetSocketAddress(InetAddress.getByName(ip),0),32)
                val path="/transfer/$token"
                return FileTransferServer(server,"http://$ip:${server.localPort}$path",path,directory,chinese,onReceived,onOpen)
            } catch(e:Exception) { server.close();throw e }
        }
    }
}
