package com.example.core.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProviderEntity::class,
        WorkspaceEntity::class,
        SessionEntity::class,
        MessageEntity::class,
        ProposedChangeEntity::class,
        JournalEntity::class,
        WorkspaceNoteEntity::class,
        ArtifactEntity::class,
        ContextSummaryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AnvilDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun sessionDao(): SessionDao
    abstract fun messageDao(): MessageDao
    abstract fun proposedChangeDao(): ProposedChangeDao
    abstract fun journalDao(): JournalDao
    abstract fun noteDao(): NoteDao
    abstract fun artifactDao(): ArtifactDao
    abstract fun contextSummaryDao(): ContextSummaryDao

    companion object {
        @Volatile
        private var INSTANCE: AnvilDatabase? = null

        fun getInstance(context: Context): AnvilDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AnvilDatabase::class.java,
                    "anvil_code.db"
                ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
            }
        }
    }
}
