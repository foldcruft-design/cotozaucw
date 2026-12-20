package com.koto.companion.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.koto.companion.data.ai.MessageKind
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val content: String,
    val providerName: String = "",
    val modelName: String = "",
    val attachmentName: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val messageKind: String = MessageKind.CHAT,
    val isError: Boolean = false,
    val tokensPerSec: Double = 0.0
)

@Serializable
@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val folder: String = "Общие",
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val dueAtMillis: Long? = null,
    val isDone: Boolean = false,
    val category: String = "Дела",
    val createdAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "memory_entries")
data class MemoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val key: String,
    val value: String,
    val enabledForAi: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "hidden_files")
data class HiddenFileEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val hidden: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_runs")
data class AgentRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val goal: String,
    val summary: String,
    val status: String, // "VERIFIED" | "FAILED" | "CANCELLED" | "UNDONE"
    val stepsCount: Int,
    val stepsJson: String,
    val undoKind: String? = null,
    val undoTargetId: String? = null,
    val undoPreviousValue: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "widgets")
data class WidgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val template: String,
    val specJson: String,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_models")
data class LocalModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val family: String,
    val fileName: String,
    val localPath: String,
    val quantization: String,
    val paramCountLabel: String,
    val fileSizeBytes: Long,
    val downloadedBytes: Long = 0L,
    val ramEstimateMb: Long,
    val purpose: String,
    val expectedSha256: String = "",
    val actualSha256: String = "",
    val status: String, // "NOT_DOWNLOADED" | "DOWNLOADING" | "PAUSED" | "READY" | "CORRUPT"
    val benchTokPerSec: Double = 0.0,
    val benchPrefillTokPerSec: Double = 0.0,
    val benchLoadMs: Long = 0L,
    val benchRamMb: Long = 0L,
    val isUserImported: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_checkpoints")
data class AgentCheckpointEntity(
    @PrimaryKey val runId: String,
    val goal: String,
    val currentStepIndex: Int,
    val stepsJson: String,
    val summarySoFar: String,
    val workspaceUri: String,
    val status: String, // "RUNNING" | "PAUSED" | "FAILED" | "VERIFIED" | "CANCELLED"
    val errorLog: String,
    val updatedAt: Long
)

@Entity(tableName = "workspace_snapshots")
data class WorkspaceSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val relativePath: String,
    val contentBefore: String,
    val note: String,
    val createdAt: Long
)

@Entity(tableName = "workspace_index")
data class WorkspaceIndexEntity(
    @PrimaryKey val id: String,
    val treeUri: String,
    val relativePath: String,
    val language: String,
    val lineCount: Int,
    val symbolsJson: String,
    val importsJson: String,
    val summary: String,
    val contentHash: String,
    val updatedAt: Long
)

@Entity(tableName = "widget_bindings")
data class WidgetBindingEntity(
    @PrimaryKey val appWidgetId: Int,
    val widgetId: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_operations")
data class AgentOperationEntity(
    @PrimaryKey val opId: String,
    val runId: String,
    val toolName: String,
    val status: String, // "COMPLETED" | "FAILED" | "CANCELLED"
    val resultSummary: String,
    val createdId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Insert
    suspend fun insert(entity: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :time, title = :title WHERE id = :id")
    suspend fun updateMeta(id: Long, title: String, time: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeForConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun getForConversation(conversationId: Long): List<MessageEntity>

    @Insert
    suspend fun insert(entity: MessageEntity): Long

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: Long, content: String)

    @Query("UPDATE messages SET content = :content, messageKind = :kind, isError = :isError WHERE id = :id")
    suspend fun updateState(id: Long, content: String, kind: String, isError: Boolean)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: Long)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAll(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity): Long

    @Delete
    suspend fun delete(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notes")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt DESC")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY category ASC, updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntryEntity>>

    @Query("SELECT * FROM memory_entries WHERE enabledForAi = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabledForAi(): List<MemoryEntryEntity>

    @Query("SELECT * FROM memory_entries ORDER BY category ASC, updatedAt DESC")
    suspend fun getAll(): List<MemoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: MemoryEntryEntity): Long

    @Delete
    suspend fun delete(entry: MemoryEntryEntity)

    @Query("DELETE FROM memory_entries")
    suspend fun clearAll()
}

@Dao
interface HiddenFileDao {
    @Query("SELECT * FROM hidden_files")
    fun observeAll(): Flow<List<HiddenFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: HiddenFileEntity)

    @Query("DELETE FROM hidden_files WHERE uriString = :uri")
    suspend fun remove(uri: String)
}

@Dao
interface AgentRunDao {
    @Query("SELECT * FROM agent_runs ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<AgentRunEntity>>

    @Insert
    suspend fun insert(entity: AgentRunEntity): Long

    @Query("UPDATE agent_runs SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("DELETE FROM agent_runs")
    suspend fun clearAll()
}

@Dao
interface WidgetDao {
    @Query("SELECT * FROM widgets ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<WidgetEntity>>

    @Query("SELECT * FROM widgets ORDER BY updatedAt DESC")
    suspend fun getAll(): List<WidgetEntity>

    @Query("SELECT * FROM widgets WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WidgetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WidgetEntity): Long

    @Query("DELETE FROM widgets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE widgets SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, updatedAt: Long)
}

@Dao
interface LocalModelDao {
    @Query("SELECT * FROM local_models ORDER BY isUserImported DESC, updatedAt DESC")
    fun observeAll(): Flow<List<LocalModelEntity>>

    @Query("SELECT * FROM local_models ORDER BY isUserImported DESC, updatedAt DESC")
    suspend fun getAll(): List<LocalModelEntity>

    @Query("SELECT * FROM local_models WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalModelEntity)

    @Query("DELETE FROM local_models WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE local_models SET benchTokPerSec = :decodeTps, benchPrefillTokPerSec = :prefillTps, benchLoadMs = :loadMs, benchRamMb = :ramMb, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateBenchmark(id: String, decodeTps: Double, prefillTps: Double, loadMs: Long, ramMb: Long, updatedAt: Long)
}

@Dao
interface AgentCheckpointDao {
    @Query("SELECT * FROM agent_checkpoints ORDER BY updatedAt DESC LIMIT 20")
    fun observeRecent(): Flow<List<AgentCheckpointEntity>>

    @Query("SELECT * FROM agent_checkpoints WHERE status IN ('RUNNING', 'PAUSED', 'FAILED') ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestResumable(): AgentCheckpointEntity?

    @Query("SELECT * FROM agent_checkpoints WHERE runId = :runId LIMIT 1")
    suspend fun getById(runId: String): AgentCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AgentCheckpointEntity)

    @Query("DELETE FROM agent_checkpoints WHERE runId = :runId")
    suspend fun deleteById(runId: String)
}

@Dao
interface WorkspaceSnapshotDao {
    @Query("SELECT * FROM workspace_snapshots WHERE treeUri = :treeUri ORDER BY createdAt DESC LIMIT 60")
    fun observeForTree(treeUri: String): Flow<List<WorkspaceSnapshotEntity>>

    @Query("SELECT * FROM workspace_snapshots WHERE treeUri = :treeUri AND relativePath = :relativePath ORDER BY createdAt DESC LIMIT 20")
    suspend fun getForFile(treeUri: String, relativePath: String): List<WorkspaceSnapshotEntity>

    @Query("SELECT * FROM workspace_snapshots WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WorkspaceSnapshotEntity?

    @Insert
    suspend fun insert(entity: WorkspaceSnapshotEntity): Long

    @Query("DELETE FROM workspace_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface WorkspaceIndexDao {
    @Query("SELECT * FROM workspace_index WHERE treeUri = :treeUri ORDER BY relativePath ASC")
    fun observeForTree(treeUri: String): Flow<List<WorkspaceIndexEntity>>

    @Query("SELECT * FROM workspace_index WHERE treeUri = :treeUri ORDER BY relativePath ASC")
    suspend fun getForTree(treeUri: String): List<WorkspaceIndexEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<WorkspaceIndexEntity>)

    @Query("DELETE FROM workspace_index WHERE treeUri = :treeUri")
    suspend fun clearForTree(treeUri: String)
}

@Dao
interface WidgetBindingDao {
    @Query("SELECT widgetId FROM widget_bindings WHERE appWidgetId = :appWidgetId LIMIT 1")
    suspend fun getWidgetId(appWidgetId: Int): Long?

    @Query("SELECT * FROM widget_bindings")
    suspend fun getAll(): List<WidgetBindingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun bind(entity: WidgetBindingEntity)

    @Query("DELETE FROM widget_bindings WHERE appWidgetId = :appWidgetId")
    suspend fun unbindAppWidget(appWidgetId: Int)

    @Query("DELETE FROM widget_bindings WHERE widgetId = :widgetId")
    suspend fun unbindByWidgetId(widgetId: Long)
}

@Dao
interface AgentOperationDao {
    @Query("SELECT * FROM agent_operations WHERE opId = :opId LIMIT 1")
    suspend fun getById(opId: String): AgentOperationEntity?

    @Query("SELECT * FROM agent_operations WHERE runId = :runId ORDER BY createdAt ASC")
    suspend fun getForRun(runId: String): List<AgentOperationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AgentOperationEntity)

    @Query("DELETE FROM agent_operations WHERE runId = :runId")
    suspend fun clearForRun(runId: String)
}

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        NoteEntity::class,
        TaskEntity::class,
        MemoryEntryEntity::class,
        HiddenFileEntity::class,
        AgentRunEntity::class,
        WidgetEntity::class,
        LocalModelEntity::class,
        AgentCheckpointEntity::class,
        WorkspaceSnapshotEntity::class,
        WorkspaceIndexEntity::class,
        WidgetBindingEntity::class,
        AgentOperationEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class KotoDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun noteDao(): NoteDao
    abstract fun taskDao(): TaskDao
    abstract fun memoryDao(): MemoryDao
    abstract fun hiddenFileDao(): HiddenFileDao
    abstract fun agentRunDao(): AgentRunDao
    abstract fun widgetDao(): WidgetDao
    abstract fun localModelDao(): LocalModelDao
    abstract fun agentCheckpointDao(): AgentCheckpointDao
    abstract fun workspaceSnapshotDao(): WorkspaceSnapshotDao
    abstract fun workspaceIndexDao(): WorkspaceIndexDao
    abstract fun widgetBindingDao(): WidgetBindingDao
    abstract fun agentOperationDao(): AgentOperationDao

    companion object {
        @Volatile
        private var INSTANCE: KotoDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS hidden_files (
                        uriString TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        hidden INTEGER NOT NULL DEFAULT 1,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_runs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        goal TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        status TEXT NOT NULL,
                        stepsCount INTEGER NOT NULL,
                        stepsJson TEXT NOT NULL,
                        undoKind TEXT,
                        undoTargetId TEXT,
                        undoPreviousValue TEXT,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN messageKind TEXT NOT NULL DEFAULT 'chat'")
                db.execSQL("ALTER TABLE messages ADD COLUMN isError INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS widgets (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        template TEXT NOT NULL,
                        specJson TEXT NOT NULL,
                        isPinned INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS local_models (
                        id TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        family TEXT NOT NULL,
                        fileName TEXT NOT NULL,
                        localPath TEXT NOT NULL,
                        quantization TEXT NOT NULL,
                        paramCountLabel TEXT NOT NULL,
                        fileSizeBytes INTEGER NOT NULL,
                        downloadedBytes INTEGER NOT NULL DEFAULT 0,
                        ramEstimateMb INTEGER NOT NULL,
                        purpose TEXT NOT NULL,
                        expectedSha256 TEXT NOT NULL DEFAULT '',
                        actualSha256 TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL,
                        benchTokPerSec REAL NOT NULL DEFAULT 0.0,
                        benchPrefillTokPerSec REAL NOT NULL DEFAULT 0.0,
                        benchLoadMs INTEGER NOT NULL DEFAULT 0,
                        benchRamMb INTEGER NOT NULL DEFAULT 0,
                        isUserImported INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_checkpoints (
                        runId TEXT NOT NULL PRIMARY KEY,
                        goal TEXT NOT NULL,
                        currentStepIndex INTEGER NOT NULL,
                        stepsJson TEXT NOT NULL,
                        summarySoFar TEXT NOT NULL,
                        workspaceUri TEXT NOT NULL,
                        status TEXT NOT NULL,
                        errorLog TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workspace_snapshots (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        treeUri TEXT NOT NULL,
                        relativePath TEXT NOT NULL,
                        contentBefore TEXT NOT NULL,
                        note TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS workspace_index (
                        id TEXT NOT NULL PRIMARY KEY,
                        treeUri TEXT NOT NULL,
                        relativePath TEXT NOT NULL,
                        language TEXT NOT NULL,
                        lineCount INTEGER NOT NULL,
                        symbolsJson TEXT NOT NULL,
                        importsJson TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        contentHash TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS widget_bindings (
                        appWidgetId INTEGER NOT NULL PRIMARY KEY,
                        widgetId INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_operations (
                        opId TEXT NOT NULL PRIMARY KEY,
                        runId TEXT NOT NULL,
                        toolName TEXT NOT NULL,
                        status TEXT NOT NULL,
                        resultSummary TEXT NOT NULL,
                        createdId TEXT,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN tokensPerSec REAL NOT NULL DEFAULT 0.0")
            }
        }

        fun getInstance(context: Context): KotoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KotoDatabase::class.java,
                    "koto_companion.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
