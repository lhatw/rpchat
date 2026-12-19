package com.rpchat.app

import android.content.Context
import com.rpchat.app.data.datastore.ApiConfigRepository
import com.rpchat.app.data.datastore.SettingsRepository
import com.rpchat.app.data.db.AppDatabase
import com.rpchat.app.domain.PromptBuilder
import com.rpchat.app.network.ModelGateway
import com.rpchat.app.util.BackupManager
import com.rpchat.app.util.AvatarStore
import com.rpchat.app.domain.MemoryRetriever
import com.rpchat.app.domain.ContextManager
import com.rpchat.app.domain.TokenEstimator
import com.rpchat.app.data.datastore.SkillRepository
import com.rpchat.app.domain.tools.ToolRegistry
import com.rpchat.app.data.datastore.EmbeddingRepository
import com.rpchat.app.data.datastore.PresetRepository

/** 简易手动依赖容器（不引入 Hilt，减少构建复杂度） */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: AppDatabase = AppDatabase.get(appContext)
    val apiConfigRepo = ApiConfigRepository(appContext)
    val settingsRepo = SettingsRepository(appContext)
    val promptBuilder = PromptBuilder()
    val modelGateway = ModelGateway()
    val backupManager = BackupManager(database, apiConfigRepo)
    val avatarStore = AvatarStore(appContext)
    val memoryRetriever = MemoryRetriever()
    val tokenEstimator = TokenEstimator
    val contextManager = ContextManager(tokenEstimator)
    val skillRepo = SkillRepository(appContext, database)
    val toolRegistry by lazy { ToolRegistry(this, appContext) }
    val embeddingRepo by lazy { EmbeddingRepository(appContext, apiConfigRepo, modelGateway) }
    val presetRepo by lazy { PresetRepository(database.presetDao()) }
}
