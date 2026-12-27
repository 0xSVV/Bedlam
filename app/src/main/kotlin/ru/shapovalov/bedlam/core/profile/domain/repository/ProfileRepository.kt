package ru.shapovalov.bedlam.core.profile.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.shapovalov.bedlam.core.profile.domain.model.Profile

interface ProfileRepository {
    fun observeAll(): Flow<List<Profile>>
    fun observe(id: String): Flow<Profile?>
    suspend fun get(id: String): Profile?
    suspend fun upsert(profile: Profile)
    /** Atomically clear the selection if it still points at this profile and delete it. */
    suspend fun delete(id: String)

    fun observeActiveId(): Flow<String?>
    suspend fun getActiveId(): String?
    suspend fun getActive(): Profile? = getActiveId()?.let { get(it) }
    suspend fun setActiveId(id: String?)
}
