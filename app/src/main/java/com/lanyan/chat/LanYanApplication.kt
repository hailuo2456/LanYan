package com.lanyan.chat

import android.app.Application
import androidx.room.Room
import com.lanyan.chat.data.archive.ChatExportService
import com.lanyan.chat.data.archive.ChatImportService
import com.lanyan.chat.data.archive.DeepseekShareClient
import com.lanyan.chat.data.local.AttachmentStorage
import com.lanyan.chat.data.local.AvatarStorage
import com.lanyan.chat.data.local.BackgroundStorage
import com.lanyan.chat.data.local.ChatImageStorage
import com.lanyan.chat.data.local.CrashLogger
import com.lanyan.chat.data.local.FileOutlineTranscriptStore
import com.lanyan.chat.data.local.LanYanDatabase
import com.lanyan.chat.data.local.MessageTextOverflowRepair
import com.lanyan.chat.data.local.SettingsStore
import com.lanyan.chat.data.remote.OpenAiClient
import com.lanyan.chat.data.repository.ChatRepository
import com.lanyan.chat.data.repository.MemoryRepository
import com.lanyan.chat.data.update.UpdateChecker
import com.lanyan.chat.domain.AttachmentReader
import com.lanyan.chat.domain.MemoryConsolidator
import com.lanyan.chat.domain.MemoryEngine
import com.lanyan.chat.domain.SuggestionEngine

class LanYanApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        container = AppContainer(this)
    }
}

class AppContainer(context: android.content.Context) {
    /** 应用级 Context：取壁纸、读系统配色这些需要 Context 的活儿用它。 */
    val appContext: android.content.Context = context.applicationContext
    private val database = Room.databaseBuilder(
        context,
        LanYanDatabase::class.java,
        "lanyan.db",
    ).addMigrations(
        LanYanDatabase.MIGRATION_1_2,
        LanYanDatabase.MIGRATION_2_3,
        LanYanDatabase.MIGRATION_3_4,
        LanYanDatabase.MIGRATION_4_5,
        LanYanDatabase.MIGRATION_5_6,
        LanYanDatabase.MIGRATION_6_7,
        LanYanDatabase.MIGRATION_7_8,
        LanYanDatabase.MIGRATION_8_9,
        LanYanDatabase.MIGRATION_9_10,
        LanYanDatabase.MIGRATION_10_11,
        LanYanDatabase.MIGRATION_11_12,
        LanYanDatabase.MIGRATION_12_13,
        LanYanDatabase.MIGRATION_13_14,
    ).build()

    val settingsStore = SettingsStore(context)
    val avatarStorage = AvatarStorage(context)
    val backgroundStorage = BackgroundStorage(context)
    val chatImageStorage = ChatImageStorage(context)
    val attachmentStorage = AttachmentStorage(context)
    val chatRepository = ChatRepository(database.conversationDao(), database.messageDao(), attachmentStorage)
    val memoryRepository = MemoryRepository(database.memoryDao())
    val modelGateway = OpenAiClient()
    val memoryEngine = MemoryEngine(memoryRepository, AttachmentReader())
    val outlineTranscriptStore = FileOutlineTranscriptStore(context)
    val messageTextOverflowRepair = MessageTextOverflowRepair(
        messageDao = database.messageDao(),
        writeAttachment = { fileName, text ->
            attachmentStorage.saveGeneratedText(fileName, text).path
        },
        removeAttachment = { path -> attachmentStorage.remove(path) },
    )
    val memoryConsolidator = MemoryConsolidator(memoryRepository, chatRepository, modelGateway, outlineTranscriptStore, AttachmentReader())
    val suggestionEngine = SuggestionEngine(modelGateway)
    val chatExportService = ChatExportService(appContext, database, BuildConfig.VERSION_NAME)
    val chatImportService = ChatImportService(appContext, database)
    val deepseekShareClient = DeepseekShareClient(appContext, database)
    val updateChecker = UpdateChecker(currentVersionName = BuildConfig.VERSION_NAME)
    val apkDownloader = com.lanyan.chat.data.update.ApkDownloader(appContext)
    val apkInstaller = com.lanyan.chat.data.update.ApkInstaller(appContext)
}
