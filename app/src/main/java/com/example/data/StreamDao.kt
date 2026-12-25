package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StreamDao {
    @Query("SELECT * FROM restream_channels ORDER BY isFavorite DESC, createdAt DESC")
    fun observeChannels(): Flow<List<RestreamChannel>>

    @Query("SELECT COUNT(*) FROM restream_channels")
    suspend fun countChannels(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannel(channel: RestreamChannel): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<RestreamChannel>)

    @Update
    suspend fun updateChannel(channel: RestreamChannel)

    @Delete
    suspend fun deleteChannel(channel: RestreamChannel)

    @Query("DELETE FROM restream_channels WHERE id = :id")
    suspend fun deleteChannelById(id: Long)

    @Query("SELECT * FROM captured_streams ORDER BY detectedAt DESC LIMIT 200")
    fun observeCapturedStreams(): Flow<List<CapturedStream>>

    @Query("SELECT COUNT(*) FROM captured_streams WHERE url = :url")
    suspend fun countCapturedByUrl(url: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCaptured(item: CapturedStream): Long

    @Query("DELETE FROM captured_streams WHERE id = :id")
    suspend fun deleteCapturedById(id: Long)

    @Query("DELETE FROM captured_streams")
    suspend fun clearCaptured()
}
