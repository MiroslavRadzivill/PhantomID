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
        if (!SlotMetaCodec.isValidPackageName(packageName)) return@withContext emptyList()
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val script = """
            if [ ! -d "$pkgDir" ]; then exit 0; fi
            for d in "$pkgDir"/*; do
              [ -d "${'$'}d" ] || continue
              BASE=${'$'}(basename "${'$'}d")
              case "${'$'}BASE" in .*) continue;; esac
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
            SlotMetaCodec.parse(jsonStr, sizeBytes)?.let { out += it }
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
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректные параметры слота")
        }
        val metaJson = SlotMetaCodec.encode(
            slotId = slotId,
            title = title,
            modelLabel = modelLabel,
            savedAtMs = System.currentTimeMillis(),
            rulesEncoded = rulesEncoded,
            valuesJson = valuesJson,
            deviceModel = deviceModel,
            deviceManufacturer = deviceManufacturer,
        )

        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val dataDir = "/data/user/0/$packageName"
        val script = """
            set -e
            am force-stop "$packageName"
            mkdir -p "$slotDir"
            chmod 700 "$SLOTS_ROOT" "$pkgDir" "$slotDir" 2>/dev/null || true
            if [ -d "$dataDir" ]; then
              TMP_TAR="$slotDir/data.tar.tmp"
              TMP_SHA="$slotDir/data.sha256.tmp"
              TAR_ERR="$slotDir/tar.err"
              rm -f "${'$'}TMP_TAR" "${'$'}TMP_SHA" "${'$'}TAR_ERR"
              tar -cf "${'$'}TMP_TAR" -C "$dataDir" --exclude='./lib' --exclude='./cache' --exclude='./code_cache' . 2>"${'$'}TAR_ERR" \
                || tar -cf "${'$'}TMP_TAR" -C "$dataDir" . 2>>"${'$'}TAR_ERR" || true
              if [ ! -s "${'$'}TMP_TAR" ]; then
                cat "${'$'}TAR_ERR" >&2 || true
                rm -f "${'$'}TMP_TAR" "${'$'}TMP_SHA" "${'$'}TAR_ERR"
                exit 1
              fi
              if ! tar -tf "${'$'}TMP_TAR" >/dev/null 2>>"${'$'}TAR_ERR"; then
                echo "Проверка целостности архива не прошла" >&2
                cat "${'$'}TAR_ERR" >&2 || true
                rm -f "${'$'}TMP_TAR" "${'$'}TMP_SHA" "${'$'}TAR_ERR"
                exit 1
              fi
              HASH=${'$'}(sha256sum "${'$'}TMP_TAR" | cut -d' ' -f1)
              if [ -z "${'$'}HASH" ]; then
                echo "Не удалось посчитать SHA-256 архива" >&2
                rm -f "${'$'}TMP_TAR" "${'$'}TMP_SHA" "${'$'}TAR_ERR"
                exit 1
              fi
              echo "${'$'}HASH  data.tar" > "${'$'}TMP_SHA"
              chmod 600 "${'$'}TMP_TAR" "${'$'}TMP_SHA" 2>/dev/null || true
              mv -f "${'$'}TMP_TAR" "$slotDir/data.tar"
              mv -f "${'$'}TMP_SHA" "$slotDir/data.sha256"
              rm -f "${'$'}TAR_ERR"
            fi
            TMP_META="$slotDir/meta.json.tmp"
            echo "$metaB64" | base64 -d > "${'$'}TMP_META"
            chmod 600 "${'$'}TMP_META" 2>/dev/null || true
            mv -f "${'$'}TMP_META" "$slotDir/meta.json"
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Слот «$title» сохранён (SHA-256 проверен)")
        } else {
            RootActionResult(false, "Ошибка сохранения слота: ${res.detail}")
        }
    }

    suspend fun restoreSlot(packageName: String, slotId: String): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val dataDir = "/data/user/0/$packageName"
        val script = """
            set -e
            [ -d "$slotDir" ] || { echo "Слот не найден" >&2; exit 1; }
            if [ -f "$slotDir/data.tar" ] && [ -d "$dataDir" ]; then
              if [ ! -s "$slotDir/data.tar" ]; then
                echo "Архив слота пуст или повреждён" >&2
                exit 1
              fi
              if [ -f "$slotDir/data.sha256" ]; then
                EXP=${'$'}(cut -d' ' -f1 "$slotDir/data.sha256" | tr -d '[:space:]')
                ACT=${'$'}(sha256sum "$slotDir/data.tar" | cut -d' ' -f1 | tr -d '[:space:]')
                if [ -z "${'$'}EXP" ] || [ "${'$'}EXP" != "${'$'}ACT" ]; then
                  echo "SHA-256 не совпадает — данные приложения не тронуты" >&2
                  exit 1
                fi
              fi
              if ! tar -tf "$slotDir/data.tar" >/dev/null 2>&1; then
                echo "Архив data.tar повреждён — данные приложения не тронуты" >&2
                exit 1
              fi
              STAGE="$pkgDir/.restore_tmp"
              ROLLBACK="$pkgDir/.rollback_tmp"
              rm -rf "${'$'}STAGE" "${'$'}ROLLBACK"
              mkdir -p "${'$'}STAGE" "${'$'}ROLLBACK"
              if ! tar -xf "$slotDir/data.tar" -C "${'$'}STAGE"; then
                rm -rf "${'$'}STAGE" "${'$'}ROLLBACK"
                echo "Ошибка распаковки во временную папку — данные не тронуты" >&2
                exit 1
              fi
              am force-stop "$packageName"
              OWNER=${'$'}(stat -c '%u:%g' "$dataDir" 2>/dev/null || true)
              rollback() {
                find "$dataDir" -mindepth 1 -maxdepth 1 ! -name 'lib' -exec rm -rf {} + 2>/dev/null || true
                for item in "${'$'}ROLLBACK"/* "${'$'}ROLLBACK"/.[!.]* "${'$'}ROLLBACK"/..?*; do
                  [ -e "${'$'}item" ] || continue
                  mv "${'$'}item" "$dataDir/" 2>/dev/null || true
                done
                if [ -n "${'$'}OWNER" ]; then chown -R "${'$'}OWNER" "$dataDir" 2>/dev/null || true; fi
                restorecon -R "$dataDir" 2>/dev/null || true
                rm -rf "${'$'}STAGE" "${'$'}ROLLBACK"
              }
              # Move current dataDir entries (except lib) into rollback snapshot on same filesystem.
              for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                [ -e "${'$'}item" ] || continue
                BASE=${'$'}(basename "${'$'}item")
                [ "${'$'}BASE" = "lib" ] && continue
                if ! mv "${'$'}item" "${'$'}ROLLBACK/"; then
                  rollback
                  echo "Не удалось подготовить откат — состояние восстановлено" >&2
                  exit 1
                fi
              done
              # Move staged entries into place; roll back cleanly on any failure.
              for item in "${'$'}STAGE"/* "${'$'}STAGE"/.[!.]* "${'$'}STAGE"/..?*; do
                [ -e "${'$'}item" ] || continue
                BASE=${'$'}(basename "${'$'}item")
                [ "${'$'}BASE" = "lib" ] && continue
                if ! mv "${'$'}item" "$dataDir/"; then
                  rollback
                  echo "Ошибка переноса данных слота — выполнен откат" >&2
                  exit 1
                fi
              done
              if [ -n "${'$'}OWNER" ]; then
                chown -R "${'$'}OWNER" "$dataDir" 2>/dev/null || true
              fi
              restorecon -R "$dataDir" 2>/dev/null || true
              rm -rf "${'$'}STAGE" "${'$'}ROLLBACK"
            fi
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Данные и личность слота восстановлены (с проверкой целостности)")
        } else {
            RootActionResult(false, "Ошибка восстановления: ${res.detail}")
        }
    }

    suspend fun deleteSlot(packageName: String, slotId: String): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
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
            if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slot.slotId)) {
                return@withContext RootActionResult(false, "Некорректный слот")
            }
            val cleanTitle = newTitle.trim()
            if (cleanTitle.isBlank()) {
                return@withContext RootActionResult(false, "Название не может быть пустым")
            }
            val metaJson = SlotMetaCodec.encode(
                slotId = slot.slotId,
                title = cleanTitle,
                modelLabel = slot.modelLabel,
                savedAtMs = slot.savedAtMs,
                rulesEncoded = slot.rulesEncoded,
                valuesJson = slot.valuesJson,
                deviceModel = slot.deviceModel,
                deviceManufacturer = slot.deviceManufacturer,
            )
            val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            val slotDir = "$SLOTS_ROOT/$packageName/${slot.slotId}"
            val res = execSu(
                "set -e; [ -d \"$slotDir\" ]; echo \"$metaB64\" | base64 -d > \"$slotDir/meta.json.tmp\"; chmod 600 \"$slotDir/meta.json.tmp\" 2>/dev/null || true; mv -f \"$slotDir/meta.json.tmp\" \"$slotDir/meta.json\"",
            )
            if (res.exitCode == 0) {
                RootActionResult(true, "Переименовано в «$cleanTitle»")
            } else {
                RootActionResult(false, "Не удалось переименовать: ${res.detail}")
            }
        }

    /**
     * Returns true when a previous interrupted restore left staging or rollback dirs behind.
     */
    suspend fun hasIncompleteRestore(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName)) return@withContext false
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val res = execSu(
            "if [ -d \"$pkgDir/.restore_tmp\" ] || [ -d \"$pkgDir/.rollback_tmp\" ]; then echo INCOMPLETE; fi",
            timeoutMs = 10_000L,
        )
        res.exitCode == 0 && res.stdout.contains("INCOMPLETE")
    }

    /**
     * Checks target app running PIDs (`/proc/<pid>/stat`) and incomplete slot restore markers
     * in a single short-lived `su` invocation (zero background polling).
     */
    suspend fun inspectProcessSync(
        packageName: String,
        exportedAtMs: Long?,
        configVersion: Long?,
    ): ProcessSyncState = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName)) {
            return@withContext ProcessSyncState.Unavailable("Некорректное имя пакета")
        }
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val d = '$'
        val script = buildString {
            append("echo ${StaleProcessDetector.MARKER_OK}; ")
            append("if [ -d \"$pkgDir/.restore_tmp\" ] || [ -d \"$pkgDir/.rollback_tmp\" ]; then echo ${StaleProcessDetector.MARKER_INCOMPLETE}; fi; ")
            append("awk '/^btime /{print \"${StaleProcessDetector.MARKER_BTIME} \" ${d}2}' /proc/stat 2>/dev/null || true; ")
            append("echo \"${StaleProcessDetector.MARKER_CLK} ${d}(getconf CLK_TCK 2>/dev/null || echo 100)\"; ")
            append("pids=\"${d}(ps -A -o PID,NAME 2>/dev/null | awk -v p=\"$packageName\" '${d}2==p || index(${d}2, p \":\")==1 {print ${d}1}')\"; ")
            append("if [ -z \"${d}pids\" ]; then pids=\"${d}(pidof \"$packageName\" 2>/dev/null || true)\"; fi; ")
            append("for pid in ${d}pids; do ")
            append("case \"${d}pid\" in ''|*[!0-9]*) continue;; esac; ")
            append("if [ -r \"/proc/${d}pid/stat\" ]; then printf '${StaleProcessDetector.MARKER_STAT} '; cat \"/proc/${d}pid/stat\" 2>/dev/null || true; fi; ")
            append("done")
        }
        val res = execSu(script, timeoutMs = 10_000L)
        if (res.exitCode != 0 && !res.stdout.contains(StaleProcessDetector.MARKER_OK)) {
            return@withContext ProcessSyncState.Unavailable("Root недоступен (${res.detail})")
        }
        val snapshot = StaleProcessDetector.parseShellOutput(res.stdout)
        StaleProcessDetector.evaluate(
            snapshot = snapshot,
            exportedAtMs = exportedAtMs,
            configVersion = configVersion,
        )
    }

    private suspend fun runRootCommand(
        packageName: String,
        command: String,
        successMessage: String,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName)) {
            return@withContext RootActionResult(false, "Некорректное имя пакета: $packageName")
        }
        val res = execSu(command)
        if (res.exitCode == 0) {
            RootActionResult(true, successMessage)
        } else {
            RootActionResult(false, "Root-команда не выполнена (${res.detail})")
        }
    }

    suspend fun disableAutoReset(packages: List<String>): RootActionResult = withContext(Dispatchers.IO) {
        val valid = packages.filter { HibernationGuard.isSafePackageName(it) }.distinct()
        if (valid.isEmpty()) {
            return@withContext RootActionResult(false, "Нет пакетов для снятия auto-reset")
        }
        val script = valid.joinToString("; ") { pkg ->
            "cmd appops set $pkg AUTO_REVOKE_PERMISSIONS_IF_UNUSED ignore"
        }
        val res = execSu(script, timeoutMs = 20_000L)
        if (res.exitCode == 0) {
            RootActionResult(true, "auto-reset снят для ${valid.size} прил.")
        } else {
            RootActionResult(false, "Root-команда не выполнена (${res.detail})")
        }
    }

    private data class ExecRes(val exitCode: Int, val stdout: String, val detail: String)

    private fun execSu(command: String, timeoutMs: Long = 60_000L): ExecRes = runCatching {
        val process = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
        val outBuf = StringBuilder()
        val errBuf = StringBuilder()
        val outThread = Thread {
            runCatching { process.inputStream.bufferedReader().use { outBuf.append(it.readText()) } }
        }.apply { isDaemon = true; start() }
        val errThread = Thread {
            runCatching { process.errorStream.bufferedReader().use { errBuf.append(it.readText()) } }
        }.apply { isDaemon = true; start() }

        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            outThread.join(1_000L)
            errThread.join(1_000L)
            return@runCatching ExecRes(-1, outBuf.toString(), "таймаут ${timeoutMs / 1000}с")
        }
        outThread.join(2_000L)
        errThread.join(2_000L)
        val exitCode = process.exitValue()
        val out = outBuf.toString()
        val err = errBuf.toString()
        val detail = err.trim().ifBlank { out.trim() }.ifBlank { "код $exitCode" }
        ExecRes(exitCode, out, detail)
    }.getOrElse { error ->
        ExecRes(-1, "", error.localizedMessage ?: "Нет Root-доступа (su)")
    }
}
