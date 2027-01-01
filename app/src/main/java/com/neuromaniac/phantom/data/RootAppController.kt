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
    val storageMode: String = SlotMetaCodec.STORAGE_TAR,
    val badgeColor: Int? = null,
)

data class SlotsSnapshot(
    val slots: List<SessionSlotInfo>,
    val currentAppHasData: Boolean,
    val currentAppSizeBytes: Long,
)

object RootAppController {
    private const val SLOTS_ROOT = "/data/adb/phantom_slots"
    private const val FAST_SLOTS_ROOT = "/data/user/0/.phantom_slots"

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

    suspend fun clearExternalMarkers(packageName: String): RootActionResult = runRootCommand(
        packageName = packageName,
        command = buildString {
            append("am force-stop ").append(packageName).append(" && ")
            append("rm -rf /storage/emulated/0/Android/media/").append(packageName)
            append(" /storage/emulated/0/Android/data/").append(packageName).append("/files")
            append(" /storage/emulated/0/Android/data/").append(packageName).append("/cache")
            append(" /data/user/0/").append(packageName).append("/files/.phantom_sd")
        },
        successMessage = "Внешние маркеры очищены",
    )

    suspend fun getSlot(packageName: String, slotId: String): SessionSlotInfo? =
        listSlots(packageName).firstOrNull { it.slotId == slotId }

    suspend fun listSlots(packageName: String): List<SessionSlotInfo> =
        listSlotsSnapshot(packageName, activeSlotId = null).slots

    suspend fun listSlotsSnapshot(packageName: String, activeSlotId: String?): SlotsSnapshot = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName)) {
            return@withContext SlotsSnapshot(emptyList(), currentAppHasData = false, currentAppSizeBytes = 0L)
        }
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val fastPkgDir = "$FAST_SLOTS_ROOT/$packageName"
        val dataDir = "/data/user/0/$packageName"
        val safeActive = activeSlotId?.takeIf { SlotMetaCodec.isValidSlotId(it) }.orEmpty()
        val d = '$'
        val script = """
            APP_HAS_DATA=0
            APP_SZ=0
            if [ -d "$dataDir" ]; then
              APP_KB=0
              for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                BASE=${d}(basename "${d}item")
                case "${d}BASE" in lib|cache|code_cache) continue;; esac
                APP_HAS_DATA=1
                ITEM_KB=${d}(du -sk "${d}item" 2>/dev/null | cut -f1)
                case "${d}ITEM_KB" in ''|*[!0-9]*) ;; *) APP_KB=${d}((APP_KB + ITEM_KB));; esac
              done
              APP_SZ=${d}((APP_KB * 1024))
            fi
            echo "___APP_STATE___"
            echo "${d}APP_HAS_DATA"
            echo "${d}APP_SZ"
            echo "___APP_END___"
            if [ ! -d "$pkgDir" ]; then exit 0; fi
            for dir in "$pkgDir"/*; do
              [ -d "${d}dir" ] || continue
              BASE=${d}(basename "${d}dir")
              case "${d}BASE" in .*) continue;; esac
              if [ -f "${d}dir/meta.json" ]; then
                HAS_TAR=0
                [ -f "${d}dir/data.tar" ] && HAS_TAR=1
                HAS_FAST_DIR=0
                LIVE_HAS_DATA=0
                if [ -d "$fastPkgDir/${d}BASE/live" ]; then
                  HAS_FAST_DIR=1
                  FIRST=${d}(ls -A "$fastPkgDir/${d}BASE/live" 2>/dev/null | head -n 1 || true)
                  [ -n "${d}FIRST" ] && LIVE_HAS_DATA=1
                fi
                if [ -n "$safeActive" ] && [ "${d}BASE" = "$safeActive" ]; then
                  if [ "${d}HAS_TAR" = "1" ] && [ "${d}APP_HAS_DATA" = "1" ]; then
                    MODE="hybrid"
                    SZ="${d}APP_SZ"
                  elif [ "${d}APP_HAS_DATA" = "1" ]; then
                    MODE="fast"
                    SZ="${d}APP_SZ"
                  elif [ "${d}HAS_TAR" = "1" ]; then
                    MODE="tar"
                    SZ=${d}(stat -c '%s' "${d}dir/data.tar" 2>/dev/null || echo 0)
                  elif [ "${d}HAS_FAST_DIR" = "1" ]; then
                    MODE="clean"
                    SZ=0
                  else
                    MODE="missing"
                    SZ=0
                  fi
                else
                  if [ "${d}LIVE_HAS_DATA" = "1" ] && [ "${d}HAS_TAR" = "1" ]; then
                    MODE="hybrid"
                    KB=${d}(du -sk "$fastPkgDir/${d}BASE/live" 2>/dev/null | cut -f1)
                    case "${d}KB" in ''|*[!0-9]*) SZ=0;; *) SZ=${d}((KB * 1024));; esac
                  elif [ "${d}LIVE_HAS_DATA" = "1" ]; then
                    MODE="fast"
                    KB=${d}(du -sk "$fastPkgDir/${d}BASE/live" 2>/dev/null | cut -f1)
                    case "${d}KB" in ''|*[!0-9]*) SZ=0;; *) SZ=${d}((KB * 1024));; esac
                  elif [ "${d}HAS_TAR" = "1" ]; then
                    MODE="tar"
                    SZ=${d}(stat -c '%s' "${d}dir/data.tar" 2>/dev/null || echo 0)
                  elif [ "${d}HAS_FAST_DIR" = "1" ]; then
                    MODE="clean"
                    SZ=0
                  else
                    MODE="missing"
                    SZ=0
                  fi
                fi
                echo "___SLOT_BEGIN___"
                echo "${d}SZ"
                echo "${d}MODE"
                cat "${d}dir/meta.json"
                echo ""
                echo "___SLOT_END___"
              fi
            done
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode != 0 || res.stdout.isBlank()) {
            return@withContext SlotsSnapshot(emptyList(), currentAppHasData = false, currentAppSizeBytes = 0L)
        }

        var currentHasData = false
        var currentSizeBytes = 0L
        val appStart = res.stdout.indexOf("___APP_STATE___")
        val appEnd = res.stdout.indexOf("___APP_END___")
        if (appStart >= 0 && appEnd > appStart) {
            val appLines = res.stdout.substring(appStart + "___APP_STATE___".length, appEnd).trim().split('\n')
            currentHasData = appLines.getOrNull(0)?.trim() == "1"
            currentSizeBytes = appLines.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
        }

        val out = mutableListOf<SessionSlotInfo>()
        val blocks = res.stdout.split("___SLOT_BEGIN___")
        for (blk in blocks) {
            val endIdx = blk.indexOf("___SLOT_END___")
            if (endIdx < 0) continue
            val lines = blk.substring(0, endIdx).trim().split('\n', limit = 3)
            if (lines.size < 3) continue
            val sizeBytes = lines[0].trim().toLongOrNull() ?: 0L
            val diskMode = SlotMetaCodec.normalizeStorageMode(lines[1])
            val jsonStr = lines[2].trim()
            SlotMetaCodec.parse(jsonStr, sizeBytes)?.let { parsed ->
                out += parsed.copy(storageMode = diskMode)
            }
        }
        SlotsSnapshot(
            slots = out.sortedByDescending { it.savedAtMs },
            currentAppHasData = currentHasData,
            currentAppSizeBytes = currentSizeBytes,
        )
    }

    suspend fun createCleanFastSlot(
        packageName: String,
        slotId: String,
        title: String,
        modelLabel: String,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
        badgeColor: Int,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректные параметры аккаунта")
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
            storageMode = SlotMetaCodec.STORAGE_CLEAN,
            badgeColor = badgeColor,
        )
        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val fastPkgDir = "$FAST_SLOTS_ROOT/$packageName"
        val fastLiveDir = "$fastPkgDir/$slotId/live"
        val script = """
            set -e
            mkdir -p "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastLiveDir"
            chmod 700 "$SLOTS_ROOT" "$pkgDir" "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastPkgDir/$slotId" "$fastLiveDir" 2>/dev/null || true
            echo "$metaB64" | base64 -d > "$slotDir/meta.json.tmp"
            chmod 600 "$slotDir/meta.json.tmp" 2>/dev/null || true
            mv -f "$slotDir/meta.json.tmp" "$slotDir/meta.json"
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Аккаунт «$title» создан")
        } else {
            RootActionResult(false, "Не удалось создать аккаунт: ${res.detail}")
        }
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
        moveOut: Boolean = false,
        preferFast: Boolean = true,
        badgeColor: Int? = null,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректные параметры слота")
        }
        val color = badgeColor ?: SlotMetaCodec.pickBadgeColor(slotId)
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val fastPkgDir = "$FAST_SLOTS_ROOT/$packageName"
        val fastSlotDir = "$fastPkgDir/$slotId"
        val dataDir = "/data/user/0/$packageName"

        if (preferFast) {
            val fastMeta = SlotMetaCodec.encode(
                slotId = slotId,
                title = title,
                modelLabel = modelLabel,
                savedAtMs = System.currentTimeMillis(),
                rulesEncoded = rulesEncoded,
                valuesJson = valuesJson,
                deviceModel = deviceModel,
                deviceManufacturer = deviceManufacturer,
                storageMode = SlotMetaCodec.STORAGE_FAST,
                badgeColor = color,
            )
            val fastMetaB64 = android.util.Base64.encodeToString(fastMeta.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            val d = '$'
            val fastScript = if (moveOut) {
                """
                set -e
                am force-stop "$packageName"
                [ -d "$dataDir" ] || { echo "Папка данных $dataDir не найдена" >&2; exit 1; }
                mkdir -p "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastSlotDir"
                chmod 700 "$SLOTS_ROOT" "$pkgDir" "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastSlotDir" 2>/dev/null || true
                DEV_DATA=${d}(stat -c '%d' "$dataDir" 2>/dev/null || echo "")
                DEV_FAST=${d}(stat -c '%d' "$fastPkgDir" 2>/dev/null || echo "")
                if [ -z "${d}DEV_DATA" ] || [ "${d}DEV_DATA" != "${d}DEV_FAST" ]; then
                  echo "CROSS_FS" >&2
                  exit 42
                fi
                rm -rf "$dataDir/cache" "$dataDir/code_cache" 2>/dev/null || true
                LIVE_PREV="$fastSlotDir/.live_prev"
                LIVE_DIR="$fastSlotDir/live"
                rm -rf "${d}LIVE_PREV"
                if [ -d "${d}LIVE_DIR" ]; then mv "${d}LIVE_DIR" "${d}LIVE_PREV"; fi
                mkdir -p "${d}LIVE_DIR"
                chmod 700 "${d}LIVE_DIR" 2>/dev/null || true
                for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                  [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                  BASE=${d}(basename "${d}item")
                  [ "${d}BASE" = "lib" ] && continue
                  if ! mv "${d}item" "${d}LIVE_DIR/"; then
                    for back in "${d}LIVE_DIR"/* "${d}LIVE_DIR"/.[!.]* "${d}LIVE_DIR"/..?*; do
                      [ -e "${d}back" ] || [ -L "${d}back" ] || continue
                      mv "${d}back" "$dataDir/" 2>/dev/null || true
                    done
                    rm -rf "${d}LIVE_DIR"
                    if [ -d "${d}LIVE_PREV" ]; then mv "${d}LIVE_PREV" "${d}LIVE_DIR"; fi
                    exit 1
                  fi
                done
                [ -d "${d}LIVE_DIR" ] || { echo "Не удалось создать папку слота" >&2; exit 1; }
                rm -rf "${d}LIVE_PREV"
                TMP_META="$slotDir/meta.json.tmp"
                echo "$fastMetaB64" | base64 -d > "${d}TMP_META"
                chmod 600 "${d}TMP_META" 2>/dev/null || true
                mv -f "${d}TMP_META" "$slotDir/meta.json"
                """.trimIndent()
            } else {
                """
                set -e
                am force-stop "$packageName"
                [ -d "$dataDir" ] || { echo "Папка данных $dataDir не найдена" >&2; exit 1; }
                mkdir -p "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastSlotDir"
                chmod 700 "$SLOTS_ROOT" "$pkgDir" "$slotDir" "$FAST_SLOTS_ROOT" "$fastPkgDir" "$fastSlotDir" 2>/dev/null || true
                DEV_DATA=${d}(stat -c '%d' "$dataDir" 2>/dev/null || echo "")
                DEV_FAST=${d}(stat -c '%d' "$fastPkgDir" 2>/dev/null || echo "")
                if [ -z "${d}DEV_DATA" ] || [ "${d}DEV_DATA" != "${d}DEV_FAST" ]; then
                  echo "CROSS_FS" >&2
                  exit 42
                fi
                LIVE_TMP="$fastSlotDir/live.tmp"
                LIVE_PREV="$fastSlotDir/.live_prev"
                LIVE_DIR="$fastSlotDir/live"
                rm -rf "${d}LIVE_TMP" "${d}LIVE_PREV"
                mkdir -p "${d}LIVE_TMP"
                chmod 700 "${d}LIVE_TMP" 2>/dev/null || true
                for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                  [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                  BASE=${d}(basename "${d}item")
                  case "${d}BASE" in lib|cache|code_cache) continue;; esac
                  cp -a "${d}item" "${d}LIVE_TMP/" || { rm -rf "${d}LIVE_TMP"; exit 1; }
                done
                if [ -d "${d}LIVE_DIR" ]; then mv "${d}LIVE_DIR" "${d}LIVE_PREV"; fi
                mv "${d}LIVE_TMP" "${d}LIVE_DIR"
                [ -d "${d}LIVE_DIR" ] || { echo "Не удалось сохранить папку слота" >&2; exit 1; }
                rm -rf "${d}LIVE_PREV"
                TMP_META="$slotDir/meta.json.tmp"
                echo "$fastMetaB64" | base64 -d > "${d}TMP_META"
                chmod 600 "${d}TMP_META" 2>/dev/null || true
                mv -f "${d}TMP_META" "$slotDir/meta.json"
                """.trimIndent()
            }
            val fastRes = execSu(fastScript)
            if (fastRes.exitCode == 0) {
                return@withContext RootActionResult(
                    true,
                    if (moveOut) "Слот «$title» перенесён мгновенно (FAST)" else "Слот «$title» сохранён (FAST)",
                )
            }
            if (moveOut) {
                return@withContext RootActionResult(false, "Ошибка быстрого переноса слота: ${fastRes.detail}")
            }
        }

        saveSlotTarInternal(
            packageName = packageName,
            slotId = slotId,
            title = title,
            modelLabel = modelLabel,
            rulesEncoded = rulesEncoded,
            valuesJson = valuesJson,
            deviceModel = deviceModel,
            deviceManufacturer = deviceManufacturer,
            badgeColor = color,
        )
    }

    private fun saveSlotTarInternal(
        packageName: String,
        slotId: String,
        title: String,
        modelLabel: String,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
        badgeColor: Int,
    ): RootActionResult {
        val metaJson = SlotMetaCodec.encode(
            slotId = slotId,
            title = title,
            modelLabel = modelLabel,
            savedAtMs = System.currentTimeMillis(),
            rulesEncoded = rulesEncoded,
            valuesJson = valuesJson,
            deviceModel = deviceModel,
            deviceManufacturer = deviceManufacturer,
            storageMode = SlotMetaCodec.STORAGE_TAR,
            badgeColor = badgeColor,
        )
        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val dataDir = "/data/user/0/$packageName"
        val d = '$'
        val script = """
            set -e
            am force-stop "$packageName"
            mkdir -p "$slotDir"
            chmod 700 "$SLOTS_ROOT" "$pkgDir" "$slotDir" 2>/dev/null || true
            if [ -d "$dataDir" ]; then
              TMP_TAR="$slotDir/data.tar.tmp"
              TMP_SHA="$slotDir/data.sha256.tmp"
              TAR_ERR="$slotDir/tar.err"
              rm -f "${d}TMP_TAR" "${d}TMP_SHA" "${d}TAR_ERR"
              tar -cf "${d}TMP_TAR" -C "$dataDir" --exclude='./lib' --exclude='./cache' --exclude='./code_cache' . 2>"${d}TAR_ERR" \
                || tar -cf "${d}TMP_TAR" -C "$dataDir" . 2>>"${d}TAR_ERR" || true
              if [ ! -s "${d}TMP_TAR" ]; then
                cat "${d}TAR_ERR" >&2 || true
                rm -f "${d}TMP_TAR" "${d}TMP_SHA" "${d}TAR_ERR"
                exit 1
              fi
              if ! tar -tf "${d}TMP_TAR" >/dev/null 2>>"${d}TAR_ERR"; then
                echo "Проверка целостности архива не прошла" >&2
                cat "${d}TAR_ERR" >&2 || true
                rm -f "${d}TMP_TAR" "${d}TMP_SHA" "${d}TAR_ERR"
                exit 1
              fi
              HASH=${d}(sha256sum "${d}TMP_TAR" | cut -d' ' -f1)
              if [ -z "${d}HASH" ]; then
                echo "Не удалось посчитать SHA-256 архива" >&2
                rm -f "${d}TMP_TAR" "${d}TMP_SHA" "${d}TAR_ERR"
                exit 1
              fi
              echo "${d}HASH  data.tar" > "${d}TMP_SHA"
              chmod 600 "${d}TMP_TAR" "${d}TMP_SHA" 2>/dev/null || true
              mv -f "${d}TMP_TAR" "$slotDir/data.tar"
              mv -f "${d}TMP_SHA" "$slotDir/data.sha256"
              rm -f "${d}TAR_ERR"
            fi
            TMP_META="$slotDir/meta.json.tmp"
            echo "$metaB64" | base64 -d > "${d}TMP_META"
            chmod 600 "${d}TMP_META" 2>/dev/null || true
            mv -f "${d}TMP_META" "$slotDir/meta.json"
        """.trimIndent()
        val res = execSu(script)
        return if (res.exitCode == 0) {
            RootActionResult(true, "Слот «$title» сохранён (TAR + SHA-256)")
        } else {
            RootActionResult(false, "Ошибка сохранения слота: ${res.detail}")
        }
    }

    suspend fun backupSlotToTar(
        packageName: String,
        slot: SessionSlotInfo,
        isActiveSlot: Boolean,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slot.slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/${slot.slotId}"
        val srcDir = if (isActiveSlot) "/data/user/0/$packageName" else "$FAST_SLOTS_ROOT/$packageName/${slot.slotId}/live"
        val metaJson = SlotMetaCodec.encode(
            slotId = slot.slotId,
            title = slot.title,
            modelLabel = slot.modelLabel,
            savedAtMs = slot.savedAtMs,
            rulesEncoded = slot.rulesEncoded,
            valuesJson = slot.valuesJson,
            deviceModel = slot.deviceModel,
            deviceManufacturer = slot.deviceManufacturer,
            storageMode = SlotMetaCodec.STORAGE_HYBRID,
            badgeColor = slot.badgeColor,
        )
        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val d = '$'
        val script = """
            set -e
            [ -d "$srcDir" ] || { echo "Данные слота не найдены" >&2; exit 1; }
            if [ "$isActiveSlot" = "true" ]; then am force-stop "$packageName"; fi
            mkdir -p "$slotDir"
            TMP_TAR="$slotDir/data.tar.tmp"
            TMP_SHA="$slotDir/data.sha256.tmp"
            rm -f "${d}TMP_TAR" "${d}TMP_SHA"
            tar -cf "${d}TMP_TAR" -C "$srcDir" --exclude='./lib' --exclude='./cache' --exclude='./code_cache' .
            [ -s "${d}TMP_TAR" ] || { rm -f "${d}TMP_TAR"; echo "Архив пуст" >&2; exit 1; }
            tar -tf "${d}TMP_TAR" >/dev/null
            HASH=${d}(sha256sum "${d}TMP_TAR" | cut -d' ' -f1)
            [ -n "${d}HASH" ] || { rm -f "${d}TMP_TAR"; exit 1; }
            echo "${d}HASH  data.tar" > "${d}TMP_SHA"
            chmod 600 "${d}TMP_TAR" "${d}TMP_SHA" 2>/dev/null || true
            mv -f "${d}TMP_TAR" "$slotDir/data.tar"
            mv -f "${d}TMP_SHA" "$slotDir/data.sha256"
            echo "$metaB64" | base64 -d > "$slotDir/meta.json.tmp"
            chmod 600 "$slotDir/meta.json.tmp" 2>/dev/null || true
            mv -f "$slotDir/meta.json.tmp" "$slotDir/meta.json"
        """.trimIndent()
        val res = execSu(script)
        if (res.exitCode == 0) {
            RootActionResult(true, "Бэкап «${slot.title}» готов (TAR + SHA-256)")
        } else {
            RootActionResult(false, "Ошибка бэкапа: ${res.detail}")
        }
    }

    suspend fun restoreSlot(
        packageName: String,
        slotId: String,
        currentActiveSlotId: String? = null,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val pkgDir = "$SLOTS_ROOT/$packageName"
        val slotDir = "$pkgDir/$slotId"
        val fastPkgDir = "$FAST_SLOTS_ROOT/$packageName"
        val targetLive = "$fastPkgDir/$slotId/live"
        val dataDir = "/data/user/0/$packageName"
        val validActive = currentActiveSlotId?.takeIf { SlotMetaCodec.isValidSlotId(it) }
        val saveKey = if (validActive != null && validActive != slotId) validActive else ".last_unsaved"
        val saveLive = if (saveKey == ".last_unsaved") "$fastPkgDir/.last_unsaved" else "$fastPkgDir/$saveKey/live"
        val d = '$'

        if (validActive == slotId) {
            val checkRes = execSu("if [ -d \"$targetLive\" ]; then am force-stop \"$packageName\"; echo ALREADY_FAST; fi")
            if (checkRes.exitCode == 0 && checkRes.stdout.contains("ALREADY_FAST")) {
                return@withContext RootActionResult(true, "Слот уже активен — профиль применён")
            }
        }

        val fastSwapScript = """
            set -e
            [ -d "$targetLive" ] || exit 43
            HAS_DATA=${d}(ls -A "$targetLive" 2>/dev/null | head -n 1 || true)
            if [ -z "${d}HAS_DATA" ] && [ -f "$slotDir/data.tar" ]; then
              exit 43
            fi
            [ -d "$dataDir" ] || { echo "Папка данных приложения не найдена" >&2; exit 1; }
            DEV_DATA=${d}(stat -c '%d' "$dataDir" 2>/dev/null || echo "")
            DEV_FAST=${d}(stat -c '%d' "$fastPkgDir" 2>/dev/null || echo "")
            if [ -z "${d}DEV_DATA" ] || [ "${d}DEV_DATA" != "${d}DEV_FAST" ]; then
              exit 43
            fi
            am force-stop "$packageName"
            OWNER=${d}(stat -c '%u:%g' "$dataDir" 2>/dev/null || echo "")
            CTX=${d}(stat -c '%C' "$dataDir" 2>/dev/null || echo "")
            SAVE_PARENT=${d}(dirname "$saveLive")
            SAVE_PREV="$fastPkgDir/.prev_live"
            mkdir -p "${d}SAVE_PARENT"
            chmod 700 "$FAST_SLOTS_ROOT" "$fastPkgDir" "${d}SAVE_PARENT" 2>/dev/null || true
            rm -rf "${d}SAVE_PREV"
            if [ -d "$saveLive" ]; then mv "$saveLive" "${d}SAVE_PREV"; fi
            mkdir -p "$saveLive"
            chmod 700 "$saveLive" 2>/dev/null || true
            rollback_fast() {
              for back in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                [ -e "${d}back" ] || [ -L "${d}back" ] || continue
                BASE=${d}(basename "${d}back")
                [ "${d}BASE" = "lib" ] && continue
                mv "${d}back" "$targetLive/" 2>/dev/null || true
              done
              for orig in "$saveLive"/* "$saveLive"/.[!.]* "$saveLive"/..?*; do
                [ -e "${d}orig" ] || [ -L "${d}orig" ] || continue
                mv "${d}orig" "$dataDir/" 2>/dev/null || true
              done
              rm -rf "$saveLive"
              if [ -d "${d}SAVE_PREV" ]; then mv "${d}SAVE_PREV" "$saveLive"; fi
            }
            for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
              [ -e "${d}item" ] || [ -L "${d}item" ] || continue
              BASE=${d}(basename "${d}item")
              [ "${d}BASE" = "lib" ] && continue
              if ! mv "${d}item" "$saveLive/"; then
                rollback_fast
                echo "Не удалось сохранить текущий слот — откат" >&2
                exit 1
              fi
            done
            FIRST_MOVED=""
            for item in "$targetLive"/* "$targetLive"/.[!.]* "$targetLive"/..?*; do
              [ -e "${d}item" ] || [ -L "${d}item" ] || continue
              BASE=${d}(basename "${d}item")
              [ "${d}BASE" = "lib" ] && continue
              if ! mv "${d}item" "$dataDir/"; then
                rollback_fast
                echo "Ошибка переноса слота — выполнен откат" >&2
                exit 1
              fi
              if [ -z "${d}FIRST_MOVED" ]; then FIRST_MOVED="$dataDir/${d}BASE"; fi
            done
            if [ -n "${d}FIRST_MOVED" ] && [ -n "${d}OWNER" ]; then
              M_OWNER=${d}(stat -c '%u:%g' "${d}FIRST_MOVED" 2>/dev/null || echo "")
              M_CTX=${d}(stat -c '%C' "${d}FIRST_MOVED" 2>/dev/null || echo "")
              if [ "${d}M_OWNER" != "${d}OWNER" ]; then
                chown -R "${d}OWNER" "$dataDir" 2>/dev/null || true
              fi
              if [ -n "${d}CTX" ] && [ "${d}M_CTX" != "${d}CTX" ]; then
                restorecon -R "$dataDir" 2>/dev/null || true
              fi
            fi
            rm -rf "${d}SAVE_PREV"
            if [ -z "${d}FIRST_MOVED" ]; then echo "SWAPPED_CLEAN"; else echo "SWAPPED_FAST"; fi
        """.trimIndent()
        val fastRes = execSu(fastSwapScript)
        if (fastRes.exitCode == 0) {
            val isClean = fastRes.stdout.contains("SWAPPED_CLEAN")
            return@withContext RootActionResult(
                true,
                if (isClean) "Активирован чистый аккаунт — открой приложение" else "Переключено мгновенно (FAST)",
            )
        }
        if (fastRes.exitCode != 43) {
            return@withContext RootActionResult(false, "Ошибка переключения слота: ${fastRes.detail}")
        }

        val tarScript = """
            set -e
            [ -d "$slotDir" ] || { echo "Слот не найден" >&2; exit 1; }
            if [ -f "$slotDir/data.tar" ] && [ -d "$dataDir" ]; then
              if [ ! -s "$slotDir/data.tar" ]; then
                echo "Архив слота пуст или повреждён" >&2
                exit 1
              fi
              if [ -f "$slotDir/data.sha256" ]; then
                EXP=${d}(cut -d' ' -f1 "$slotDir/data.sha256" | tr -d '[:space:]')
                ACT=${d}(sha256sum "$slotDir/data.tar" | cut -d' ' -f1 | tr -d '[:space:]')
                if [ -z "${d}EXP" ] || [ "${d}EXP" != "${d}ACT" ]; then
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
              rm -rf "${d}STAGE" "${d}ROLLBACK"
              mkdir -p "${d}STAGE" "${d}ROLLBACK"
              if ! tar -xf "$slotDir/data.tar" -C "${d}STAGE"; then
                rm -rf "${d}STAGE" "${d}ROLLBACK"
                echo "Ошибка распаковки во временную папку — данные не тронуты" >&2
                exit 1
              fi
              am force-stop "$packageName"
              OWNER=${d}(stat -c '%u:%g' "$dataDir" 2>/dev/null || true)
              rollback() {
                find "$dataDir" -mindepth 1 -maxdepth 1 ! -name 'lib' -exec rm -rf {} + 2>/dev/null || true
                for item in "${d}ROLLBACK"/* "${d}ROLLBACK"/.[!.]* "${d}ROLLBACK"/..?*; do
                  [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                  mv "${d}item" "$dataDir/" 2>/dev/null || true
                done
                if [ -n "${d}OWNER" ]; then chown -R "${d}OWNER" "$dataDir" 2>/dev/null || true; fi
                restorecon -R "$dataDir" 2>/dev/null || true
                rm -rf "${d}STAGE" "${d}ROLLBACK"
              }
              for item in "$dataDir"/* "$dataDir"/.[!.]* "$dataDir"/..?*; do
                [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                BASE=${d}(basename "${d}item")
                [ "${d}BASE" = "lib" ] && continue
                if ! mv "${d}item" "${d}ROLLBACK/"; then
                  rollback
                  echo "Не удалось подготовить откат — состояние восстановлено" >&2
                  exit 1
                fi
              done
              for item in "${d}STAGE"/* "${d}STAGE"/.[!.]* "${d}STAGE"/..?*; do
                [ -e "${d}item" ] || [ -L "${d}item" ] || continue
                BASE=${d}(basename "${d}item")
                [ "${d}BASE" = "lib" ] && continue
                if ! mv "${d}item" "$dataDir/"; then
                  rollback
                  echo "Ошибка переноса данных слота — выполнен откат" >&2
                  exit 1
                fi
              done
              if [ -n "${d}OWNER" ]; then
                chown -R "${d}OWNER" "$dataDir" 2>/dev/null || true
              fi
              restorecon -R "$dataDir" 2>/dev/null || true
              rm -rf "${d}STAGE" "${d}ROLLBACK"
            else
              echo "Данные слота отсутствуют" >&2
              exit 1
            fi
        """.trimIndent()
        val res = execSu(tarScript)
        if (res.exitCode == 0) {
            RootActionResult(true, "Данные и личность слота восстановлены (TAR + SHA-256)")
        } else {
            RootActionResult(false, "Ошибка восстановления: ${res.detail}")
        }
    }

    suspend fun deleteSlot(packageName: String, slotId: String): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val res = execSu("rm -rf \"$SLOTS_ROOT/$packageName/$slotId\" \"$FAST_SLOTS_ROOT/$packageName/$slotId\"")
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
                storageMode = slot.storageMode,
                badgeColor = slot.badgeColor,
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

    suspend fun updateSlotIdentity(
        packageName: String,
        slot: SessionSlotInfo,
        modelLabel: String,
        rulesEncoded: String,
        valuesJson: String,
        deviceModel: String?,
        deviceManufacturer: String?,
    ): RootActionResult = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName) || !SlotMetaCodec.isValidSlotId(slot.slotId)) {
            return@withContext RootActionResult(false, "Некорректный слот")
        }
        val metaJson = SlotMetaCodec.encode(
            slotId = slot.slotId,
            title = slot.title,
            modelLabel = modelLabel,
            savedAtMs = System.currentTimeMillis(),
            rulesEncoded = rulesEncoded,
            valuesJson = valuesJson,
            deviceModel = deviceModel,
            deviceManufacturer = deviceManufacturer,
            storageMode = slot.storageMode,
            badgeColor = slot.badgeColor,
        )
        val metaB64 = android.util.Base64.encodeToString(metaJson.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val slotDir = "$SLOTS_ROOT/$packageName/${slot.slotId}"
        val res = execSu(
            "set -e; [ -d \"$slotDir\" ]; echo \"$metaB64\" | base64 -d > \"$slotDir/meta.json.tmp\"; chmod 600 \"$slotDir/meta.json.tmp\" 2>/dev/null || true; mv -f \"$slotDir/meta.json.tmp\" \"$slotDir/meta.json\"",
        )
        if (res.exitCode == 0) {
            RootActionResult(true, "Образ «${slot.title}» обновлён ($modelLabel)")
        } else {
            RootActionResult(false, "Не удалось обновить образ: ${res.detail}")
        }
    }

    suspend fun isBackgroundRestricted(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(packageName)) return@withContext false
        val res = execSu("am get-standby-bucket \"$packageName\" 2>/dev/null || true", timeoutMs = 10_000L)
        if (res.exitCode != 0) return@withContext false
        val bucket = res.stdout.trim().toIntOrNull() ?: return@withContext false
        bucket >= 45
    }

    suspend fun setBackgroundRestricted(packageName: String, restricted: Boolean): RootActionResult =
        withContext(Dispatchers.IO) {
            if (!SlotMetaCodec.isValidPackageName(packageName)) {
                return@withContext RootActionResult(false, "Некорректное имя пакета")
            }
            val bucket = if (restricted) "restricted" else "active"
            val appop = if (restricted) "ignore" else "allow"
            val res = execSu(
                "am set-standby-bucket \"$packageName\" $bucket && cmd appops set \"$packageName\" RUN_ANY_IN_BACKGROUND $appop",
                timeoutMs = 10_000L,
            )
            if (res.exitCode == 0) {
                RootActionResult(
                    true,
                    if (restricted) "Фон ограничен (standby: restricted)" else "Фон снова разрешён (standby: active)",
                )
            } else {
                RootActionResult(false, "Не удалось изменить фоновый режим: ${res.detail}")
            }
        }

    suspend fun launchApp(packageName: String, componentShort: String?): RootActionResult =
        withContext(Dispatchers.IO) {
            if (!SlotMetaCodec.isValidPackageName(packageName)) {
                return@withContext RootActionResult(false, "Некорректное имя пакета")
            }
            val safeComp = componentShort?.takeIf { Regex("^[a-zA-Z0-9_./\\$-]+$").matches(it) }
            val cmd = if (safeComp != null) {
                "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n \"$safeComp\""
            } else {
                "cmd package resolve-activity --brief -c android.intent.category.LAUNCHER \"$packageName\" | tail -n 1 | xargs -r am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 -n"
            }
            val res = execSu(cmd, timeoutMs = 10_000L)
            if (res.exitCode == 0 && !res.stdout.contains("Error:", ignoreCase = true) && !res.detail.contains("Error:", ignoreCase = true)) {
                RootActionResult(true, "Запущено")
            } else {
                RootActionResult(false, res.detail)
            }
        }

    suspend fun allowHomeShortcuts(ownPackageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!SlotMetaCodec.isValidPackageName(ownPackageName)) return@withContext false
        val res = execSu(
            "cmd appops set \"$ownPackageName\" 10017 allow 2>/dev/null || cmd appops set \"$ownPackageName\" \"MIUIOP(10017)\" allow 2>/dev/null || true",
            timeoutMs = 8_000L,
        )
        res.exitCode == 0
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

    private enum class SuMountMode { MOUNT_MASTER, NSENTER, PLAIN }

    @Volatile
    private var cachedSuMountMode: SuMountMode? = null

    private data class ExecRes(val exitCode: Int, val stdout: String, val detail: String)

    private fun resolveSuMountMode(): SuMountMode {
        cachedSuMountMode?.let { return it }
        val nsCheck = "S=\$(readlink /proc/self/ns/mnt 2>/dev/null); P=\$(readlink /proc/1/ns/mnt 2>/dev/null); [ -n \"\$S\" ] && [ \"\$S\" = \"\$P\" ] && echo NS_OK || echo NS_DIFF"
        val mmProbe = runSuRaw(arrayOf("su", "-M", "-c", nsCheck), timeoutMs = 8_000L)
        if (mmProbe.exitCode == 0 && mmProbe.stdout.contains("NS_OK")) {
            cachedSuMountMode = SuMountMode.MOUNT_MASTER
            return SuMountMode.MOUNT_MASTER
        }
        val nsProbe = runSuRaw(
            arrayOf("su", "-c", "command -v nsenter >/dev/null 2>&1 && nsenter -t 1 -m -- /system/bin/sh -c '$nsCheck'"),
            timeoutMs = 8_000L,
        )
        if (nsProbe.exitCode == 0 && nsProbe.stdout.contains("NS_OK")) {
            cachedSuMountMode = SuMountMode.NSENTER
            return SuMountMode.NSENTER
        }
        return SuMountMode.PLAIN
    }

    private fun execSu(command: String, timeoutMs: Long = 60_000L): ExecRes {
        val argv = when (resolveSuMountMode()) {
            SuMountMode.MOUNT_MASTER -> arrayOf("su", "-M", "-c", command)
            SuMountMode.NSENTER -> {
                val b64 = android.util.Base64.encodeToString(
                    command.toByteArray(Charsets.UTF_8),
                    android.util.Base64.NO_WRAP,
                )
                arrayOf("su", "-c", "echo '$b64' | base64 -d | nsenter -t 1 -m -- /system/bin/sh")
            }
            SuMountMode.PLAIN -> arrayOf("su", "-c", command)
        }
        return runSuRaw(argv, timeoutMs)
    }

    private fun runSuRaw(argv: Array<String>, timeoutMs: Long): ExecRes = runCatching {
        val process = Runtime.getRuntime().exec(argv)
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
