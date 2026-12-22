package com.neuromaniac.phantom.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class RootActionResult(
    val success: Boolean,
    val message: String,
)

data class SessionSlotInfo(
    val slotId: String,
    val title: String,
    val modelLabel: String,
    val savedAtMs: Long,
    val sizeBytes: Long,
    val rulesEncoded: String,
    val valuesJson: String,
    val deviceModel: String?,
    val deviceManufacturer: String?,
)

object RootAppController {
    private val validPackageRegex = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*$")
    private val validSlotRegex = Regex("^[a-zA-Z0-9_-]{1,32}$")
    private const val SLOTS_ROOT = "/data/adb/phantom_slots"

    suspend fun forceStop(packageName: String): RootActionResult = runRootCommand(
        packageName = packageName,
        command = "am force-stop $packageName",
        successMessage = "Приложение остановлено",
    )

    suspend fun clearDataAndForceStop(packageName: String): RootActionResult = reincarnateClean(packageName)

    /**
     * Deep wipe for 1-tap Reincarnation: stops target, executes `pm clear`,
     * and purges external/media markers and Phantom's virtual storage sandbox.
     */
    suspend fun reincarnateClean(packageName: String): RootActionResult = runRootCommand(
        packageName = packageName,
        command = buildString {
            append("am force-stop ").append(packageName).append(" && ")
            append("pm clear ").append(packageName).append(" && ")
            append("rm -rf /storage/emulated/0/Android/media/").append(packageName)
            append(" /storage/emulated/0/Android/data/").append(packageName).append("/files")
            append(" /storage/emulated/0/Android/data/").append(packageName).append("/cache")
            append(" /data/user/0/").append(packageName).append("/files/.phantom_sd")
        },
        successMessage = "Данные, кэш и песочница полностью очищены",
    )

    suspend fun listSlots(packageName: String): List<SessionSlotInfo> = withContext(Dispatchers.IO) {
        if (!validPackageRegex.matches(packageName)) return@withContext emptyList()
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val script = """
            if [ ! -d "$pkgDir" ]; then exit 0; fi
            for d in "$pkgDir"/*; do
              [ -d "${'$'}d" ] || continue
              if [ -f "${'$'}d/meta.json" ]; then
                SZ=${'$'}(stat -c '%s' "${'$'}d/data.tar" 2>/dev/null || echo 0)
                echo "___SLOT_BEGIN___"
                echo "${'$'}SZ"
                cat "${'$'}d/meta.json"
                echo ""
                echo "___SLOT_END___"
              fi
            done
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode != 0 || res.stdout.isBlank()) return@withContext emptyList()

        val out = mutableListOf<SessionSlotInfo>()
        val blocks = res.stdout.split("___SLOT_BEGIN___")
        for (blk in blocks) {
            val endIdx = blk.indexOf("___SLOT_END___")
            if (endIdx < 0) continue
            val content = blk.substring(0, endIdx).trim()
            val nl = content.indexOf('\n')
            if (nl < 0) continue
            val sizeBytes = content.substring(0, nl).trim().toLongOrNull() ?: 0L
            val jsonStr = content.substring(nl + 1).trim()
            runCatching {
                val obj = JSONObject(jsonStr)
                out += SessionSlotInfo(
                    slotId = obj.getString("slotId"),
                    title = obj.optString("title", obj.getString("slotId")),
                    modelLabel = obj.optString("modelLabel", ""),
                    savedAtMs = obj.optLong("savedAtMs", 0L),
                    sizeBytes = sizeBytes,
                    rulesEncoded = obj.optString("rules", ""),
                    valuesJson = obj.optString("values", "{}"),
                    deviceModel = obj.optString("deviceModel").takeIf { it.isNotBlank() },
                    deviceManufacturer = obj.optString("deviceManufacturer").takeIf { it.isNotBlank() },
                )
            }
        }
        out.sortedByDescending { it.savedAtMs }
    }

    suspend fun saveSlot(
        packageName: String,
        slotId: String,
        title: String,
        modelLabel: String,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!validPackageRegex.matches(packageName) || !validSlotRegex.matches(slotId)) {
            return@withContext RootActionResult(false, "Некорректные параметры слота")
        }
        val metaJson = JSONObject().apply {
            put("slotId", slotId)
            put("title", title)
            put("modelLabel", modelLabel)
            put("savedAtMs", System.currentTimeMillis())
            put("rules", rulesEncoded)
            put("values", valuesJson)
            put("deviceModel", deviceModel ?: "")
            put("deviceManufacturer", deviceManufacturer ?: "")
        }.toString()

        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val slotDir = "$SLOTS_ROOT/$packageName/$slotId"
        val dataDir = "/data/user/0/$packageName"
        val script = """
            set -e
            am force-stop "$packageName"
            mkdir -p "$slotDir"
            if [ -d "$dataDir" ]; then
              rm -f "$slotDir/data.tar" "$slotDir/tar.err"
              tar -cf "$slotDir/data.tar" -C "$dataDir" --exclude='./lib' --exclude='./cache' --exclude='./code_cache' . 2>"$slotDir/tar.err" || tar -cf "$slotDir/data.tar" -C "$dataDir" . 2>>"$slotDir/tar.err" || true
              if [ ! -s "$slotDir/data.tar" ]; then
                cat "$slotDir/tar.err" >&2 || true
                exit 1
              fi
              rm -f "$slotDir/tar.err"
            fi
            echo "$metaB64" | base64 -d > "$slotDir/meta.json"
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Слот «$title» сохранён")
        } else {
            RootActionResult(false, "Ошибка сохранения слота: ${res.detail}")
        }
    }

    suspend fun restoreSlot(packageName: String, slotId: String): RootActionResult = withContext(Dispatchers.IO) {
        if (!validPackageRegex.matches(packageName) || !validSlotRegex.matches(slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val slotDir = "$SLOTS_ROOT/$packageName/$slotId"
        val dataDir = "/data/user/0/$packageName"
        val script = """
            set -e
            [ -d "$slotDir" ] || { echo "Слот не найден"; exit 1; }
            am force-stop "$packageName"
            OWNER=${'$'}(stat -c '%u:%g' "$dataDir" 2>/dev/null || true)
            if [ -f "$slotDir/data.tar" ] && [ -d "$dataDir" ]; then
              find "$dataDir" -mindepth 1 -maxdepth 1 ! -name 'lib' -exec rm -rf {} + 2>/dev/null || true
              tar -xf "$slotDir/data.tar" -C "$dataDir"
              if [ -n "${'$'}OWNER" ]; then
                chown -R "${'$'}OWNER" "$dataDir" 2>/dev/null || true
              fi
              restorecon -R "$dataDir" 2>/dev/null || true
            fi
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Данные и личность слота восстановлены")
        } else {
            RootActionResult(false, "Ошибка восстановления: ${res.detail}")
        }
    }

    suspend fun deleteSlot(packageName: String, slotId: String): RootActionResult = withContext(Dispatchers.IO) {
        if (!validPackageRegex.matches(packageName) || !validSlotRegex.matches(slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val res = execSu("rm -rf \"$SLOTS_ROOT/$packageName/$slotId\"")
        if (res.exitCode == 0) {
            RootActionResult(true, "Слот удалён")
        } else {
            RootActionResult(false, "Не удалось удалить слот: ${res.detail}")
        }
    }

    suspend fun renameSlot(packageName: String, slot: SessionSlotInfo, newTitle: String): RootActionResult =
        withContext(Dispatchers.IO) {
            if (!validPackageRegex.matches(packageName) || !validSlotRegex.matches(slot.slotId)) {
                return@withContext RootActionResult(false, "Некорректный слот")
            }
            val cleanTitle = newTitle.trim()
            if (cleanTitle.isBlank()) {
                return@withContext RootActionResult(false, "Название не может быть пустым")
            }
            val metaJson = JSONObject().apply {
                put("slotId", slot.slotId)
                put("title", cleanTitle)
                put("modelLabel", slot.modelLabel)
                put("savedAtMs", slot.savedAtMs)
                put("rules", slot.rulesEncoded)
                put("values", slot.valuesJson)
                put("deviceModel", slot.deviceModel ?: "")
                put("deviceManufacturer", slot.deviceManufacturer ?: "")
            }.toString()
            val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            val slotDir = "$SLOTS_ROOT/$packageName/${slot.slotId}"
            val res = execSu("[ -d \"$slotDir\" ] && echo \"$metaB64\" | base64 -d > \"$slotDir/meta.json\"")
            if (res.exitCode == 0) {
                RootActionResult(true, "Переименовано в «$cleanTitle»")
            } else {
                RootActionResult(false, "Не удалось переименовать: ${res.detail}")
            }
        }

    private suspend fun runRootCommand(
        packageName: String,
        command: String,
        successMessage: String,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!validPackageRegex.matches(packageName)) {
            return@withContext RootActionResult(false, "Некорректное имя пакета: $packageName")
        }
        val res = execSu(command)
        if (res.exitCode == 0) {
            RootActionResult(true, successMessage)
        } else {
            RootActionResult(false, "Root-команда не выполнена (${res.detail})")
        }
    }

    private data class ExecRes(val exitCode: Int, val stdout: String, val detail: String)

    private fun execSu(command: String): ExecRes = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val out = process.inputStream.bufferedReader().readText()
        val err = process.errorStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        val detail = err.trim().ifBlank { out.trim() }.ifBlank { "код $exitCode" }
        ExecRes(exitCode, out, detail)
    }.getOrElse { error ->
        ExecRes(-1, "", error.localizedMessage ?: "Нет Root-доступа (su)")
    }
}
