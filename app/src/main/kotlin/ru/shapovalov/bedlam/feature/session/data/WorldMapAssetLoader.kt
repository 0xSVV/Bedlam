package ru.shapovalov.bedlam.feature.session.data

import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.feature.session.domain.model.WorldMapData

/**
 * Process-cached loader for the bundled `world_map.bin` vector asset.
 */
internal object WorldMapAssetLoader {
    private const val WORLD_MAP_ASSET = "world_map.bin"

    private val mutex = Mutex()

    @Volatile
    private var cached: WorldMapData? = null

    suspend fun load(assets: AssetManager): WorldMapData? {
        cached?.let { return it }
        return mutex.withLock {
            cached?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                runCatching {
                    assets.open(WORLD_MAP_ASSET).use(::decodeWorldMap)
                }.getOrNull()
            }?.also { cached = it }
        }
    }
}
