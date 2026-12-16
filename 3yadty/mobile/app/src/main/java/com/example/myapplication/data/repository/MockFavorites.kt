package com.example.myapplication.data.repository
import com.example.myapplication.domain.repository.*

import androidx.compose.runtime.mutableStateListOf

object MockFavorites : FavoritesRepository {
    private val ids = mutableStateListOf<Int>()
    override fun contains(id: Int) = id in ids
    override suspend fun toggle(id: Int) { if (!ids.remove(id)) ids.add(id) }
    override suspend fun remove(id: Int) { ids.remove(id) }
}
