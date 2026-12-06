package id.danzku.motionstudio

/**
 * Shared design-time settings for one motion project.
 * Export settings (codec, fps, bitrate and encoder preset) remain separate.
 */
data class MotionProjectSettings(
    val resolution: String = "1080p",
    val aspectRatio: String = "16:9",
    val customWidth: Int = 1920,
    val customHeight: Int = 1080,
    val customRatioNumerator: Int = 16,
    val customRatioDenominator: Int = 9,
    val durationSeconds: Int = 8,
    val backgroundMode: String = "Transparent",
    val backgroundColor: String = "#071321",
    val playbackSpeed: Double = 1.0,
    val trimStartSeconds: Int = 0,
    val trimEndSeconds: Int = 0
) {
    fun effectiveTrimRange(): Pair<Int, Int> {
        val dur = durationSeconds.coerceIn(1, 30)
        val start = trimStartSeconds.coerceIn(0, (dur - 1).coerceAtLeast(0))
        val rawEnd = if (trimEndSeconds <= 0 || trimEndSeconds > dur) dur else trimEndSeconds
        val end = rawEnd.coerceIn((start + 1).coerceAtMost(dur), dur)
        return start to end
    }

    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("schema", "danzku-motion-project")
        .put("version", 1)
        .put("resolution", resolution)
        .put("aspectRatio", aspectRatio)
        .put("customWidth", customWidth)
        .put("customHeight", customHeight)
        .put("customRatioNumerator", customRatioNumerator)
        .put("customRatioDenominator", customRatioDenominator)
        .put("durationSeconds", durationSeconds)
        .put("backgroundMode", backgroundMode)
        .put("backgroundColor", backgroundColor)
        .put("playbackSpeed", playbackSpeed)
        .put("trimStartSeconds", trimStartSeconds)
        .put("trimEndSeconds", trimEndSeconds)

    companion object {
        fun fromJson(json: org.json.JSONObject): MotionProjectSettings {
            require(json.optString("schema") == "danzku-motion-project") {
                "Metadata bukan proyek DanzKu Motion"
            }
            val rawBg = json.optString("backgroundMode", "Transparent").let {
                if (it.equals("Original", ignoreCase = true)) "Transparent" else it
            }
            val dur = json.optInt("durationSeconds", 8).coerceIn(1, 30)
            val tStart = json.optInt("trimStartSeconds", 0).coerceIn(0, (dur - 1).coerceAtLeast(0))
            val tEndRaw = json.optInt("trimEndSeconds", 0)
            val tEnd = if (tEndRaw <= 0) 0 else tEndRaw.coerceIn((tStart + 1).coerceAtMost(dur), dur)
            return MotionProjectSettings(
                resolution = json.optString("resolution", "1080p").takeIf {
                    it in setOf("720p", "1080p", "2K", "4K", "Custom")
                } ?: "1080p",
                aspectRatio = json.optString("aspectRatio", "16:9").takeIf {
                    it in setOf("16:9", "9:16", "1:1", "4:5", "21:9", "Custom")
                } ?: "16:9",
                customWidth = json.optInt("customWidth", 1920).coerceIn(320, 7680).let { it - (it % 2) },
                customHeight = json.optInt("customHeight", 1080).coerceIn(320, 7680).let { it - (it % 2) },
                customRatioNumerator = json.optInt("customRatioNumerator", 16).coerceIn(1, 100),
                customRatioDenominator = json.optInt("customRatioDenominator", 9).coerceIn(1, 100),
                durationSeconds = dur,
                backgroundMode = rawBg.takeIf {
                    it in setOf("Transparent", "Solid", "Green Screen")
                } ?: "Transparent",
                backgroundColor = json.optString("backgroundColor", "#071321").takeIf {
                    it.matches(Regex("^#[0-9A-Fa-f]{6}$"))
                } ?: "#071321",
                playbackSpeed = json.optDouble("playbackSpeed", 1.0).coerceIn(0.25, 4.0),
                trimStartSeconds = tStart,
                trimEndSeconds = tEnd
            )
        }
    }
}
