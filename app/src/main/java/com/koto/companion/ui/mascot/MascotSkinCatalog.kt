package com.koto.companion.ui.mascot

import com.koto.companion.R
import com.koto.companion.domain.model.CustomSkinRecord
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinSettings
import com.koto.companion.domain.model.MascotSkinSpec
import com.koto.companion.domain.model.SkinAtmosphere
import com.koto.companion.domain.model.SkinCategory

/**
 * Resolved built-in drawable resource with optional horizontal flip for single-angle skins.
 */
data class ResolvedSkinDrawable(
    val resId: Int,
    val mirrorX: Boolean = false
)

/**
 * Authoritative catalog of all 10 offline built-in Koto skins plus user-imported custom skins.
 * Classic sprites remain completely untouched in drawable-nodpi/koto_*.png.
 */
object MascotSkinCatalog {

    val builtInSkins: List<MascotSkinSpec> = listOf(
        MascotSkinSpec(
            id = "classic",
            name = "Classic",
            subtitle = "Оригинальный Koto",
            description = "Классический серебристый вислоухий Koto со всеми 7 оригинальными ракурсами.",
            category = SkinCategory.CLASSIC,
            atmosphere = SkinAtmosphere.SILVER_MINIMAL,
            accentArgb = 0xFFDCE4EDL,
            bgTopArgb = 0xFF28313CL,
            bgBottomArgb = 0xFF141920L,
            glowArgb = 0x42CFD8E3L,
            isBuiltIn = true,
            isMultiAngle = true,
            supportedPoses = listOf(
                MascotPose.FRONT,
                MascotPose.THREE_QUARTER_RIGHT,
                MascotPose.THREE_QUARTER_LEFT,
                MascotPose.SIDE_RIGHT,
                MascotPose.SIDE_LEFT,
                MascotPose.BACK,
                MascotPose.BACK_THREE_QUARTER
            )
        ),
        MascotSkinSpec(
            id = "business",
            name = "Business",
            subtitle = "Строгий костюм · 6 углов",
            description = "Деловой графитовый костюм, белая рубашка и алый галстук. Полный набор ракурсов.",
            category = SkinCategory.STYLE,
            atmosphere = SkinAtmosphere.GRAPHITE_EXEC,
            accentArgb = 0xFFD65A64L,
            bgTopArgb = 0xFF262A34L,
            bgBottomArgb = 0xFF111319L,
            glowArgb = 0x3DB94752L,
            isBuiltIn = true,
            isMultiAngle = true,
            supportedPoses = listOf(
                MascotPose.FRONT,
                MascotPose.THREE_QUARTER_RIGHT,
                MascotPose.THREE_QUARTER_LEFT,
                MascotPose.SIDE_RIGHT,
                MascotPose.SIDE_LEFT,
                MascotPose.BACK
            )
        ),
        MascotSkinSpec(
            id = "developer",
            name = "Developer",
            subtitle = "Тёмный зип-худи",
            description = "Минималистичное чёрное худи для ночных сессий с кодом и локальными моделями.",
            category = SkinCategory.STYLE,
            atmosphere = SkinAtmosphere.DARK_CODE,
            accentArgb = 0xFF5EEAD4L,
            bgTopArgb = 0xFF162426L,
            bgBottomArgb = 0xFF0C1214L,
            glowArgb = 0x363AD1BFL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "gentleman",
            name = "Gentleman",
            subtitle = "Смокинг и бабочка",
            description = "Классический чёрный смокинг на бархатном фоне с мягкими серебристыми бликами.",
            category = SkinCategory.STYLE,
            atmosphere = SkinAtmosphere.VELVET_SILVER,
            accentArgb = 0xFFE5EAF0L,
            bgTopArgb = 0xFF22232AL,
            bgBottomArgb = 0xFF0D0E12L,
            glowArgb = 0x3AE2E8F0L,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "cyber",
            name = "Cyber",
            subtitle = "Неоновый тех-костюм",
            description = "Графитовая куртка будущего с бирюзовой подсветкой швов и ледяным отблеском.",
            category = SkinCategory.FANTASY,
            atmosphere = SkinAtmosphere.CYBER_NEON,
            accentArgb = 0xFF38BDF8L,
            bgTopArgb = 0xFF0E293BL,
            bgBottomArgb = 0xFF08121CL,
            glowArgb = 0x4A22D3EEL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "snow",
            name = "Snow",
            subtitle = "Белоснежный и лёд",
            description = "Снежный пушистый котёнок с голубыми глазами в атмосфере прозрачного зимнего стекла.",
            category = SkinCategory.FANTASY,
            atmosphere = SkinAtmosphere.ICY_SNOW,
            accentArgb = 0xFFBAE6FDL,
            bgTopArgb = 0xFF2E4960L,
            bgBottomArgb = 0xFF142230L,
            glowArgb = 0x4E93C5FDL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "dark",
            name = "Dark",
            subtitle = "Обсидиановая ночь",
            description = "Глубокий угольный окрас с янтарным взглядом и мягким обсидиановым переливом.",
            category = SkinCategory.FANTASY,
            atmosphere = SkinAtmosphere.OBSIDIAN_SHIMMER,
            accentArgb = 0xFFF5B759L,
            bgTopArgb = 0xFF1D1B1EL,
            bgBottomArgb = 0xFF09090BL,
            glowArgb = 0x36D99A44L,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "cozy",
            name = "Cozy",
            subtitle = "Вязаный свитер",
            description = "Тёплый объёмный свитер овсяного оттенка с мягким вечерним свечением.",
            category = SkinCategory.STYLE,
            atmosphere = SkinAtmosphere.WARM_COZY,
            accentArgb = 0xFFEBC394L,
            bgTopArgb = 0xFF3A2D23L,
            bgBottomArgb = 0xFF1B140FL,
            glowArgb = 0x42E0B07BL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "royal",
            name = "Royal",
            subtitle = "Мантия и корона",
            description = "Бордовая бархатная мантия с горностаем и золотой короной на сияющем фоне.",
            category = SkinCategory.FANTASY,
            atmosphere = SkinAtmosphere.ROYAL_GOLD,
            accentArgb = 0xFFF2C86BL,
            bgTopArgb = 0xFF3B1B24L,
            bgBottomArgb = 0xFF160B10L,
            glowArgb = 0x48EAB84CL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        ),
        MascotSkinSpec(
            id = "detective",
            name = "Detective",
            subtitle = "Тренч и твидовая кепи",
            description = "Винтажный сыщик в бежевом тренче и клетчатой шляпе с янтарной сепией.",
            category = SkinCategory.STYLE,
            atmosphere = SkinAtmosphere.VINTAGE_DETECTIVE,
            accentArgb = 0xFFD9AE73L,
            bgTopArgb = 0xFF362A1EL,
            bgBottomArgb = 0xFF16110CL,
            glowArgb = 0x40C6924FL,
            isBuiltIn = true,
            isMultiAngle = false,
            supportedPoses = listOf(MascotPose.FRONT)
        )
    )

    fun allSkins(customSkins: List<CustomSkinRecord>): List<MascotSkinSpec> {
        if (customSkins.isEmpty()) return builtInSkins
        val customSpecs = customSkins.map { rec ->
            MascotSkinSpec(
                id = rec.id,
                name = rec.name,
                subtitle = rec.subtitle,
                description = "Импортированный офлайн-скин (${rec.supportedPoses.size} ракурс.).",
                category = SkinCategory.CUSTOM,
                atmosphere = SkinAtmosphere.CUSTOM_GLASS,
                accentArgb = 0xFFDCE4EDL,
                bgTopArgb = 0xFF23303DL,
                bgBottomArgb = 0xFF10161DL,
                glowArgb = 0x3A9FB8D4L,
                isBuiltIn = false,
                isMultiAngle = rec.supportedPoses.size > 1,
                supportedPoses = rec.supportedPoses,
                customDirName = rec.dirName
            )
        }
        return builtInSkins + customSpecs
    }

    fun findById(skinId: String, customSkins: List<CustomSkinRecord> = emptyList()): MascotSkinSpec {
        val target = skinId.trim().lowercase()
        return allSkins(customSkins).firstOrNull { it.id == target } ?: builtInSkins.first()
    }

    /**
     * Resolves a built-in drawable resource for the given skinId and pose.
     * Single-angle skins gracefully mirror horizontally when walking or looking left.
     */
    fun resolveBuiltInDrawable(skinId: String, pose: MascotPose): ResolvedSkinDrawable {
        return when (skinId.trim().lowercase()) {
            "business" -> when (pose) {
                MascotPose.FRONT -> ResolvedSkinDrawable(R.drawable.koto_skin_business_front)
                MascotPose.THREE_QUARTER_RIGHT -> ResolvedSkinDrawable(R.drawable.koto_skin_business_tq_right)
                MascotPose.THREE_QUARTER_LEFT -> ResolvedSkinDrawable(R.drawable.koto_skin_business_tq_left)
                MascotPose.SIDE_RIGHT -> ResolvedSkinDrawable(R.drawable.koto_skin_business_side_right)
                MascotPose.SIDE_LEFT -> ResolvedSkinDrawable(R.drawable.koto_skin_business_side_left)
                MascotPose.BACK, MascotPose.BACK_THREE_QUARTER -> ResolvedSkinDrawable(R.drawable.koto_skin_business_back)
            }
            "developer" -> singleAngle(R.drawable.koto_skin_developer_front, pose)
            "gentleman" -> singleAngle(R.drawable.koto_skin_gentleman_front, pose)
            "cyber" -> singleAngle(R.drawable.koto_skin_cyber_front, pose)
            "snow" -> singleAngle(R.drawable.koto_skin_snow_front, pose)
            "dark" -> singleAngle(R.drawable.koto_skin_dark_front, pose)
            "cozy" -> singleAngle(R.drawable.koto_skin_cozy_front, pose)
            "royal" -> singleAngle(R.drawable.koto_skin_royal_front, pose)
            "detective" -> singleAngle(R.drawable.koto_skin_detective_front, pose)
            MascotSkinSettings.DEFAULT_SKIN_ID -> resolveClassic(pose)
            else -> resolveClassic(pose)
        }
    }

    fun resolvePreviewDrawable(skinId: String): Int = resolveBuiltInDrawable(skinId, MascotPose.FRONT).resId

    private fun resolveClassic(pose: MascotPose): ResolvedSkinDrawable {
        val res = when (pose) {
            MascotPose.FRONT -> R.drawable.koto_front
            MascotPose.THREE_QUARTER_RIGHT -> R.drawable.koto_three_quarter
            MascotPose.THREE_QUARTER_LEFT -> R.drawable.koto_three_quarter_left
            MascotPose.SIDE_RIGHT -> R.drawable.koto_side_right
            MascotPose.SIDE_LEFT -> R.drawable.koto_side_left
            MascotPose.BACK -> R.drawable.koto_back
            MascotPose.BACK_THREE_QUARTER -> R.drawable.koto_back_three_quarter
        }
        return ResolvedSkinDrawable(res, mirrorX = false)
    }

    private fun singleAngle(resId: Int, pose: MascotPose): ResolvedSkinDrawable {
        val mirror = pose == MascotPose.SIDE_LEFT || pose == MascotPose.THREE_QUARTER_LEFT
        return ResolvedSkinDrawable(resId, mirrorX = mirror)
    }
}
