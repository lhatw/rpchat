package com.rpchat.app.util

import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import com.rpchat.app.data.db.CharacterEntity

/** 角色模板 JSON 导入导出（无损还原所有模板字段） */
object CharacterJson {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private data class Card(
        val name: String,
        val description: String = "",
        val opening: String = "",
        @SerializedName("memory_doc") val memoryDoc: String = "",
        @SerializedName("example_dialogue") val exampleDialogue: String = "",
        @SerializedName("custom_prefix") val customPrefix: String = "",
        @SerializedName("custom_suffix") val customSuffix: String = "",
        @SerializedName("format") val format: String = "rpchat-template-v1"
    )

    fun toJson(entity: CharacterEntity): String = gson.toJson(
        Card(
            name = entity.name,
            description = entity.description,
            opening = entity.opening,
            memoryDoc = entity.memoryDoc,
            exampleDialogue = entity.exampleDialogue,
            customPrefix = entity.customPrefix,
            customSuffix = entity.customSuffix
        )
    )

    fun fromJson(json: String): CharacterEntity? = try {
        val card = gson.fromJson(json, Card::class.java)
        if (card == null || card.name.isBlank()) null
        else CharacterEntity(
            name = card.name,
            description = card.description,
            opening = card.opening,
            memoryDoc = card.memoryDoc,
            exampleDialogue = card.exampleDialogue,
            customPrefix = card.customPrefix,
            customSuffix = card.customSuffix
        )
    } catch (e: Exception) {
        null
    }
}
