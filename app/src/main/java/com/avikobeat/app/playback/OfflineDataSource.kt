package com.avikobeat.app.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

// The player's http source in the Myket build (Flavor.localOnly): it opens
// nothing, so only the phone's own files (content:, file:) can play.
@UnstableApi
class OfflineDataSource : DataSource {
    override fun addTransferListener(transferListener: TransferListener) {}
    override fun open(dataSpec: DataSpec): Long = throw IOException("songs on the phone only: ${dataSpec.uri.scheme} is not played in this build")
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw IOException("not open")
    override fun getUri(): Uri? = null
    override fun close() {}

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = OfflineDataSource()
    }
}
