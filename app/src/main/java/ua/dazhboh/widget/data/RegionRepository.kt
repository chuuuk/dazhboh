package ua.dazhboh.widget.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.dazhboh.widget.data.model.RegionSource
import java.io.InputStream

object RegionRepository {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseSources(inputStream: InputStream): List<RegionSource> {
        val text = inputStream.bufferedReader().use { it.readText() }
        return parseSources(text)
    }

    fun parseSources(jsonText: String): List<RegionSource> {
        val cleanJson = jsonText.removePrefix("\uFEFF").trim()
        val root = json.parseToJsonElement(cleanJson).jsonArray
        val result = mutableListOf<RegionSource>()
        for (elem in root) {
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: continue
            val name = obj["name"]?.jsonPrimitive?.content ?: id
            val nameEn = obj["nameEn"]?.jsonPrimitive?.content ?: id
            val primaryUrl = obj["primaryUrl"]?.jsonPrimitive?.content ?: ""
            val backupUrl = obj["backupUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val format = obj["format"]?.jsonPrimitive?.content ?: "svitlo"
            val queues = obj["queues"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            result.add(
                RegionSource(
                    id = id,
                    name = name,
                    nameEn = nameEn,
                    primaryUrl = primaryUrl,
                    backupUrl = backupUrl,
                    format = format,
                    queues = queues
                )
            )
        }
        return result
    }
}
