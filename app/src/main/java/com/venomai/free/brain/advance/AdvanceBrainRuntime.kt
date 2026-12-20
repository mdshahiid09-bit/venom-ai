package com.venomai.free.brain.advance

import android.content.Context

object AdvanceBrainRuntime {
    @Volatile private var initialized = false
    @Volatile private var storeRef: BrainMemoryStore? = null
    @Volatile private var engineRef: AdvanceBrainEngine? = null

    fun ensure(context: Context): Pair<AdvanceBrainEngine, BrainMemoryStore> {
        val curEngine = engineRef
        val curStore = storeRef
        if (initialized && curEngine != null && curStore != null) {
            return curEngine to curStore
        }
        return synchronized(this) {
            val s = storeRef ?: BrainMemoryStore(context.applicationContext).also { storeRef = it }
            val e = engineRef ?: AdvanceBrainEngine(s.loadConfig()).also { engineRef = it }
            initialized = true
            e to s
        }
    }

    fun engine(context: Context): AdvanceBrainEngine = ensure(context).first
    fun store(context: Context): BrainMemoryStore = ensure(context).second

    fun updateConfig(context: Context, config: AdvanceBrainConfig) {
        val (engine, store) = ensure(context)
        store.saveConfig(config)
        engine.updateConfig(store.loadConfig())
    }
}
