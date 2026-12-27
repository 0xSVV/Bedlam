package ru.shapovalov.bedlam.core.profile.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {

    @Query("SELECT * FROM profiles ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles WHERE id = :id")
    fun observe(id: String): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun get(id: String): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE id = (SELECT activeProfileId FROM app_settings WHERE id = 0)")
    suspend fun getActive(): ProfileEntity?

    @Upsert
    suspend fun upsert(entity: ProfileEntity)

    @Query("UPDATE app_settings SET activeProfileId = NULL WHERE id = 0 AND activeProfileId = :id")
    suspend fun clearSelectionIfActive(id: String)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteRow(id: String)

    @Transaction
    suspend fun delete(id: String) {
        clearSelectionIfActive(id)
        deleteRow(id)
    }
}
