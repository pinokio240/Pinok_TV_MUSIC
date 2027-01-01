package com.pinok.tvmusic.data

import android.content.Context

/** Простой контейнер зависимостей приложения. */
object AppGraph {
    lateinit var store: VkSessionStore
        private set
    lateinit var api: VkApi
        private set
    lateinit var repository: VkMusicRepository
        private set

    fun init(context: Context) {
        if (::store.isInitialized) return
        store = VkSessionStore.get(context)
        api = VkApi(store)
        repository = VkMusicRepository(api, store)
    }
}
