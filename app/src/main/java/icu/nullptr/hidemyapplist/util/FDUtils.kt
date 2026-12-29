package icu.nullptr.hidemyapplist.util

import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import icu.nullptr.hidemyapplist.common.Constants.PROVIDER_AUTHORITY
import icu.nullptr.hidemyapplist.service.ServiceProvider

object FDUtils {
    fun readFromPipe(descriptor: ParcelFileDescriptor) =
        ParcelFileDescriptor.AutoCloseInputStream(descriptor)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }

    fun writeIntoPipe(provider: ServiceProvider, args: String): ParcelFileDescriptor {
        val uri = "content://${PROVIDER_AUTHORITY}".toUri()

        return provider.openPipeHelper(
            uri, "text/plain", null, args) { output, _, _, _, args ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output)
                    .bufferedWriter(Charsets.UTF_8)
                    .use {
                        it.write(args)
                        it.flush()
                    }
            } catch (_: Throwable) {
            }
        }
    }
}
