package com.nrlptt.pttapp.codec

enum class ToneNetwork { NRL, DMR, FMO }
enum class TailToneEncoding { G711, OPUS, AMBE }
data class TailTonePreparedKey(val network: ToneNetwork, val encoding: TailToneEncoding, val clipId: String)

class TailTonePreparedCache {
    private val storage = mutableMapOf<TailTonePreparedKey, List<ByteArray>>()
    private var generation = 0

    @Synchronized fun beginPreparation(): Int {
        generation++
        storage.clear()
        return generation
    }

    @get:Synchronized val currentGeneration: Int get() = generation

    @Synchronized fun frames(key: TailTonePreparedKey): List<ByteArray>? = storage[key]?.map { it.copyOf() }

    @Synchronized fun store(frames: List<ByteArray>, key: TailTonePreparedKey, generation: Int) {
        if (generation == this.generation) storage[key] = frames.map { it.copyOf() }
    }

    @Synchronized fun storeAll(values: Map<TailTonePreparedKey, List<ByteArray>>, generation: Int) {
        if (generation == this.generation) storage.putAll(values.mapValues { entry -> entry.value.map { it.copyOf() } })
    }

    @Synchronized fun removeAll() {
        generation++
        storage.clear()
    }
}
