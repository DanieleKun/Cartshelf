package app.archivefetcher.download

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Writes at any position of a file in the folder the user picked, so several connections can fill it at once.
 * Not every storage provider allows it (cloud folders, for one): then [SegmentsUnsupportedException] is thrown
 * and the download continues over a single connection.
 */
class SafSegmentSink(context: Context, uri: Uri) : SegmentSink {
    private val stream: ParcelFileDescriptor.AutoCloseOutputStream
    private val channel: FileChannel

    init {
        val descriptor = try {
            context.contentResolver.openFileDescriptor(uri, "rw")
        } catch (_: Exception) {
            null
        } ?: throw SegmentsUnsupportedException("the folder does not allow writing at any position")
        try {
            Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_SET)
        } catch (_: ErrnoException) {
            descriptor.close()
            throw SegmentsUnsupportedException("the file cannot be written at any position")
        }
        stream = ParcelFileDescriptor.AutoCloseOutputStream(descriptor)
        channel = stream.channel
    }

    override fun write(position: Long, buffer: ByteArray, offset: Int, length: Int) {
        val data = ByteBuffer.wrap(buffer, offset, length)
        var at = position
        while (data.hasRemaining()) at += channel.write(data, at)
    }

    override fun flush() {
        channel.force(false)
    }

    override fun close() {
        stream.close()
    }
}
