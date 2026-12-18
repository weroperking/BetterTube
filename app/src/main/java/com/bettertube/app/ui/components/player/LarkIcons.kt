package com.bettertube.app.ui.components.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Sleek custom geometric vector iconography for BetterTube's media players and sheets.
 * Drawn on a 24dp grid with clean 1.8dp rounded-cap strokes and soft filled silhouettes.
 */
object LarkIcons {
    private val Ink = SolidColor(Color.White)

    private fun strokeVector(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector =
        ImageVector.Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = autoMirror,
            )
            .apply(block)
            .build()

    private fun ImageVector.Builder.strokePath(
        strokeWidth: Float = 1.85f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = Ink,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            block()
        }
    }

    private fun ImageVector.Builder.filledPath(
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = Ink,
            pathFillType = PathFillType.NonZero,
        ) {
            block()
        }
    }

    val BackChevron: ImageVector by lazy {
        strokeVector("LarkBackChevron", autoMirror = true) {
            strokePath(2.1f) {
                moveTo(15f, 5.5f)
                lineTo(8.5f, 12f)
                lineTo(15f, 18.5f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeVector("LarkChevronDown") {
            strokePath(2.0f) {
                moveTo(6.5f, 9.5f)
                lineTo(12f, 15f)
                lineTo(17.5f, 9.5f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeVector("LarkChevronRight", autoMirror = true) {
            strokePath(2.0f) {
                moveTo(9.5f, 6.5f)
                lineTo(15f, 12f)
                lineTo(9.5f, 17.5f)
            }
        }
    }

    val MoreDots: ImageVector by lazy {
        strokeVector("LarkMoreDots") {
            filledPath {
                moveTo(12f, 5f); arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 5f); close()
                moveTo(12f, 10.5f); arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 10.5f); close()
                moveTo(12f, 16f); arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 16f); close()
            }
        }
    }

    val CheckAccent: ImageVector by lazy {
        strokeVector("LarkCheck") {
            strokePath(2.2f) {
                moveTo(5.5f, 12.5f)
                lineTo(10f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val PlaySolid: ImageVector by lazy {
        strokeVector("LarkPlaySolid") {
            filledPath {
                moveTo(7.4f, 5.2f)
                curveTo(6.8f, 4.85f, 6.1f, 5.28f, 6.1f, 5.96f)
                lineTo(6.1f, 18.04f)
                curveTo(6.1f, 18.72f, 6.8f, 19.15f, 7.4f, 18.8f)
                lineTo(18.2f, 12.76f)
                curveTo(18.8f, 12.42f, 18.8f, 11.58f, 18.2f, 11.24f)
                close()
            }
        }
    }

    val PauseSolid: ImageVector by lazy {
        strokeVector("LarkPauseSolid") {
            filledPath {
                moveTo(7f, 5.5f); lineTo(9.8f, 5.5f); lineTo(9.8f, 18.5f); lineTo(7f, 18.5f); close()
                moveTo(14.2f, 5.5f); lineTo(17f, 5.5f); lineTo(17f, 18.5f); lineTo(14.2f, 18.5f); close()
            }
        }
    }

    val SkipPrev: ImageVector by lazy {
        strokeVector("LarkSkipPrev") {
            filledPath {
                moveTo(5.5f, 5.5f); lineTo(7.6f, 5.5f); lineTo(7.6f, 18.5f); lineTo(5.5f, 18.5f); close()
                moveTo(17.9f, 5.6f)
                curveTo(18.4f, 5.28f, 19f, 5.64f, 19f, 6.23f)
                lineTo(19f, 17.77f)
                curveTo(19f, 18.36f, 18.4f, 18.72f, 17.9f, 18.4f)
                lineTo(9.1f, 12.63f)
                curveTo(8.65f, 12.33f, 8.65f, 11.67f, 9.1f, 11.37f)
                close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        strokeVector("LarkSkipNext") {
            filledPath {
                moveTo(16.4f, 5.5f); lineTo(18.5f, 5.5f); lineTo(18.5f, 18.5f); lineTo(16.4f, 18.5f); close()
                moveTo(6.1f, 5.6f)
                curveTo(5.6f, 5.28f, 5f, 5.64f, 5f, 6.23f)
                lineTo(5f, 17.77f)
                curveTo(5f, 18.36f, 5.6f, 18.72f, 6.1f, 18.4f)
                lineTo(14.9f, 12.63f)
                curveTo(15.35f, 12.33f, 15.35f, 11.67f, 14.9f, 11.37f)
                close()
            }
        }
    }

    val Rewind10: ImageVector by lazy {
        strokeVector("LarkRewind10") {
            strokePath(1.9f) {
                moveTo(12f, 5.2f)
                curveTo(16.1f, 5.2f, 19.3f, 8.4f, 19.3f, 12.5f)
                curveTo(19.3f, 16.6f, 16.1f, 19.6f, 12f, 19.6f)
                curveTo(8.4f, 19.6f, 5.4f, 17.1f, 4.8f, 13.7f)
                moveTo(8.5f, 5.6f)
                lineTo(12.2f, 3.3f)
                moveTo(8.5f, 5.6f)
                lineTo(11.8f, 8.2f)
            }
            strokePath(1.75f) {
                moveTo(9.8f, 10.7f); lineTo(9.8f, 15.3f)
                moveTo(12.6f, 10.7f)
                curveTo(13.9f, 10.7f, 14.8f, 11.6f, 14.8f, 13f)
                curveTo(14.8f, 14.4f, 13.9f, 15.3f, 12.6f, 15.3f)
                curveTo(11.6f, 15.3f, 11f, 14.4f, 11f, 13f)
                curveTo(11f, 11.6f, 11.6f, 10.7f, 12.6f, 10.7f)
            }
        }
    }

    val Forward10: ImageVector by lazy {
        strokeVector("LarkForward10") {
            strokePath(1.9f) {
                moveTo(12f, 5.2f)
                curveTo(7.9f, 5.2f, 4.7f, 8.4f, 4.7f, 12.5f)
                curveTo(4.7f, 16.6f, 7.9f, 19.6f, 12f, 19.6f)
                curveTo(15.6f, 19.6f, 18.6f, 17.1f, 19.2f, 13.7f)
                moveTo(15.5f, 5.6f)
                lineTo(11.8f, 3.3f)
                moveTo(15.5f, 5.6f)
                lineTo(12.2f, 8.2f)
            }
            strokePath(1.75f) {
                moveTo(9.4f, 10.7f); lineTo(9.4f, 15.3f)
                moveTo(12.4f, 10.7f)
                curveTo(13.7f, 10.7f, 14.6f, 11.6f, 14.6f, 13f)
                curveTo(14.6f, 14.4f, 13.7f, 15.3f, 12.4f, 15.3f)
                curveTo(11.4f, 15.3f, 10.8f, 14.4f, 10.8f, 13f)
                curveTo(10.8f, 11.6f, 11.4f, 10.7f, 12.4f, 10.7f)
            }
        }
    }

    val SpeedDial: ImageVector by lazy {
        strokeVector("LarkSpeedDial") {
            strokePath(1.8f) {
                moveTo(4.4f, 16.8f)
                curveTo(3.6f, 15.3f, 3.2f, 13.7f, 3.2f, 12f)
                curveTo(3.2f, 7.1f, 7.1f, 3.2f, 12f, 3.2f)
                curveTo(16.9f, 3.2f, 20.8f, 7.1f, 20.8f, 12f)
                curveTo(20.8f, 13.7f, 20.4f, 15.3f, 19.6f, 16.8f)
                moveTo(12f, 13.2f)
                lineTo(16.4f, 8.8f)
            }
            filledPath {
                moveTo(12f, 11.8f); arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 11.8f); close()
            }
        }
    }

    val Headphones: ImageVector by lazy {
        strokeVector("LarkHeadphones") {
            strokePath(1.85f) {
                moveTo(4.2f, 14.2f)
                lineTo(4.2f, 11.8f)
                curveTo(4.2f, 7.4f, 7.7f, 4f, 12f, 4f)
                curveTo(16.3f, 4f, 19.8f, 7.4f, 19.8f, 11.8f)
                lineTo(19.8f, 14.2f)
                moveTo(4.2f, 13.5f); lineTo(6.4f, 13.5f); lineTo(6.4f, 18.8f); lineTo(4.2f, 18.8f); close()
                moveTo(17.6f, 13.5f); lineTo(19.8f, 13.5f); lineTo(19.8f, 18.8f); lineTo(17.6f, 18.8f); close()
            }
        }
    }

    val Videocam: ImageVector by lazy {
        strokeVector("LarkVideocam") {
            strokePath(1.85f) {
                moveTo(3.5f, 7.5f)
                curveTo(3.5f, 6.4f, 4.4f, 5.5f, 5.5f, 5.5f)
                lineTo(14f, 5.5f)
                curveTo(15.1f, 5.5f, 16f, 6.4f, 16f, 7.5f)
                lineTo(16f, 16.5f)
                curveTo(16f, 17.6f, 15.1f, 18.5f, 14f, 18.5f)
                lineTo(5.5f, 18.5f)
                curveTo(4.4f, 18.5f, 3.5f, 17.6f, 3.5f, 16.5f)
                close()
                moveTo(16f, 10.2f); lineTo(20.6f, 7.3f); lineTo(20.6f, 16.7f); lineTo(16f, 13.8f)
            }
        }
    }

    val AspectExpand: ImageVector by lazy {
        strokeVector("LarkAspectExpand") {
            strokePath(1.9f) {
                moveTo(4.5f, 8.8f); lineTo(4.5f, 4.5f); lineTo(8.8f, 4.5f)
                moveTo(15.2f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 8.8f)
                moveTo(19.5f, 15.2f); lineTo(19.5f, 19.5f); lineTo(15.2f, 19.5f)
                moveTo(8.8f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 15.2f)
            }
        }
    }

    val LockClosed: ImageVector by lazy {
        strokeVector("LarkLockClosed") {
            strokePath(1.85f) {
                moveTo(8.2f, 10f)
                lineTo(8.2f, 7.4f)
                curveTo(8.2f, 5.2f, 9.9f, 3.6f, 12f, 3.6f)
                curveTo(14.1f, 3.6f, 15.8f, 5.2f, 15.8f, 7.4f)
                lineTo(15.8f, 10f)
                moveTo(5.6f, 10.2f)
                lineTo(18.4f, 10.2f)
                lineTo(18.4f, 19.8f)
                lineTo(5.6f, 19.8f)
                close()
                moveTo(12f, 14.2f); lineTo(12f, 16.4f)
            }
        }
    }

    val LockUnlocked: ImageVector by lazy {
        strokeVector("LarkLockUnlocked") {
            strokePath(1.85f) {
                moveTo(8.2f, 10f)
                lineTo(8.2f, 7.3f)
                curveTo(8.2f, 5.1f, 9.9f, 3.6f, 12f, 3.6f)
                curveTo(13.8f, 3.6f, 15.1f, 4.7f, 15.5f, 6.3f)
                moveTo(5.6f, 10.2f)
                lineTo(18.4f, 10.2f)
                lineTo(18.4f, 19.8f)
                lineTo(5.6f, 19.8f)
                close()
                moveTo(12f, 14.2f); lineTo(12f, 16.4f)
            }
        }
    }

    val QueueList: ImageVector by lazy {
        strokeVector("LarkQueueList", autoMirror = true) {
            strokePath(1.9f) {
                moveTo(4f, 6.5f); lineTo(16f, 6.5f)
                moveTo(4f, 11.8f); lineTo(13.5f, 11.8f)
                moveTo(4f, 17.1f); lineTo(11f, 17.1f)
            }
            filledPath {
                moveTo(15.2f, 13.4f); lineTo(20.6f, 16.6f); lineTo(15.2f, 19.8f); close()
            }
        }
    }

    val EqualizerBars: ImageVector by lazy {
        strokeVector("LarkEqualizerBars") {
            strokePath(1.9f) {
                moveTo(6.5f, 4.5f); lineTo(6.5f, 19.5f)
                moveTo(12f, 4.5f); lineTo(12f, 19.5f)
                moveTo(17.5f, 4.5f); lineTo(17.5f, 19.5f)
            }
            filledPath {
                moveTo(6.5f, 7.6f); arcTo(1.7f, 1.7f, 0f, true, true, 6.49f, 7.6f); close()
                moveTo(12f, 13.6f); arcTo(1.7f, 1.7f, 0f, true, true, 11.99f, 13.6f); close()
                moveTo(17.5f, 9.4f); arcTo(1.7f, 1.7f, 0f, true, true, 17.49f, 9.4f); close()
            }
        }
    }

    val AudioWave: ImageVector by lazy {
        strokeVector("LarkAudioWave") {
            strokePath(2.0f) {
                moveTo(4.5f, 10f); lineTo(4.5f, 14f)
                moveTo(8.3f, 7f); lineTo(8.3f, 17f)
                moveTo(12f, 4.5f); lineTo(12f, 19.5f)
                moveTo(15.7f, 7.5f); lineTo(15.7f, 16.5f)
                moveTo(19.5f, 10.5f); lineTo(19.5f, 13.5f)
            }
        }
    }

    val LyricsBubble: ImageVector by lazy {
        strokeVector("LarkLyricsBubble") {
            strokePath(1.8f) {
                moveTo(4.5f, 6.5f)
                curveTo(4.5f, 5.2f, 5.6f, 4.2f, 6.9f, 4.2f)
                lineTo(17.1f, 4.2f)
                curveTo(18.4f, 4.2f, 19.5f, 5.2f, 19.5f, 6.5f)
                lineTo(19.5f, 14.5f)
                curveTo(19.5f, 15.8f, 18.4f, 16.8f, 17.1f, 16.8f)
                lineTo(10.5f, 16.8f)
                lineTo(6.2f, 20f)
                lineTo(6.2f, 16.8f)
                curveTo(5.2f, 16.6f, 4.5f, 15.6f, 4.5f, 14.5f)
                close()
                moveTo(8.5f, 9f); lineTo(15.5f, 9f)
                moveTo(8.5f, 12.4f); lineTo(13.2f, 12.4f)
            }
        }
    }

    val BackToVideoArrow: ImageVector by lazy {
        strokeVector("LarkBackToVideoArrow") {
            strokePath(1.85f) {
                moveTo(4.2f, 6.2f)
                lineTo(19.8f, 6.2f)
                lineTo(19.8f, 17.8f)
                lineTo(4.2f, 17.8f)
                close()
                moveTo(9.2f, 14.2f); lineTo(14.8f, 9.6f)
                moveTo(11.4f, 9.4f); lineTo(15f, 9.4f); lineTo(15f, 13f)
            }
        }
    }

    val FavoriteFilled: ImageVector by lazy {
        strokeVector("LarkFavoriteFilled") {
            filledPath {
                moveTo(12f, 20.2f)
                curveTo(12f, 20.2f, 3.6f, 14.6f, 3.6f, 8.9f)
                curveTo(3.6f, 6.1f, 5.8f, 4.1f, 8.4f, 4.1f)
                curveTo(10.1f, 4.1f, 11.4f, 5f, 12f, 6.2f)
                curveTo(12.6f, 5f, 13.9f, 4.1f, 15.6f, 4.1f)
                curveTo(18.2f, 4.1f, 20.4f, 6.1f, 20.4f, 8.9f)
                curveTo(20.4f, 14.6f, 12f, 20.2f, 12f, 20.2f)
                close()
            }
        }
    }

    val FavoriteOutline: ImageVector by lazy {
        strokeVector("LarkFavoriteOutline") {
            strokePath(1.85f) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 3.8f, 14.5f, 3.8f, 8.9f)
                curveTo(3.8f, 6.2f, 5.9f, 4.3f, 8.4f, 4.3f)
                curveTo(10.1f, 4.3f, 11.4f, 5.2f, 12f, 6.4f)
                curveTo(12.6f, 5.2f, 13.9f, 4.3f, 15.6f, 4.3f)
                curveTo(18.1f, 4.3f, 20.2f, 6.2f, 20.2f, 8.9f)
                curveTo(20.2f, 14.5f, 12f, 20f, 12f, 20f)
                close()
            }
        }
    }

    val ShareModern: ImageVector by lazy {
        strokeVector("LarkShareModern") {
            strokePath(1.85f) {
                moveTo(12f, 14.8f); lineTo(12f, 4.2f)
                moveTo(8.2f, 8f); lineTo(12f, 4.2f); lineTo(15.8f, 8f)
                moveTo(5.2f, 12.5f); lineTo(5.2f, 19.2f); lineTo(18.8f, 19.2f); lineTo(18.8f, 12.5f)
            }
        }
    }

    val HideVaultEye: ImageVector by lazy {
        strokeVector("LarkHideVaultEye") {
            strokePath(1.85f) {
                moveTo(3.2f, 12f)
                curveTo(5.4f, 8.2f, 8.4f, 6.5f, 12f, 6.5f)
                curveTo(15.6f, 6.5f, 18.6f, 8.2f, 20.8f, 12f)
                curveTo(18.6f, 15.8f, 15.6f, 17.5f, 12f, 17.5f)
                curveTo(8.4f, 17.5f, 5.4f, 15.8f, 3.2f, 12f)
                close()
                moveTo(4.2f, 4.2f); lineTo(19.8f, 19.8f)
            }
        }
    }

    val OpenExternal: ImageVector by lazy {
        strokeVector("LarkOpenExternal", autoMirror = true) {
            strokePath(1.85f) {
                moveTo(14f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 10f)
                moveTo(11f, 13f); lineTo(19.5f, 4.5f)
                moveTo(18f, 14f); lineTo(18f, 19.2f); lineTo(4.8f, 19.2f); lineTo(4.8f, 6f); lineTo(10f, 6f)
            }
        }
    }

    val DeleteTrash: ImageVector by lazy {
        strokeVector("LarkDeleteTrash") {
            strokePath(1.85f) {
                moveTo(4.5f, 7f); lineTo(19.5f, 7f)
                moveTo(9.2f, 7f); lineTo(9.8f, 4.5f); lineTo(14.2f, 4.5f); lineTo(14.8f, 7f)
                moveTo(6.8f, 7f); lineTo(7.6f, 19.5f); lineTo(16.4f, 19.5f); lineTo(17.2f, 7f)
                moveTo(10.2f, 10.5f); lineTo(10.2f, 16f)
                moveTo(13.8f, 10.5f); lineTo(13.8f, 16f)
            }
        }
    }

    val EditPencil: ImageVector by lazy {
        strokeVector("LarkEditPencil") {
            strokePath(1.85f) {
                moveTo(14.8f, 5.2f); lineTo(18.8f, 9.2f); lineTo(8.5f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 15.5f); close()
                moveTo(12.6f, 7.4f); lineTo(16.6f, 11.4f)
            }
        }
    }

    val TimerClock: ImageVector by lazy {
        strokeVector("LarkTimerClock") {
            strokePath(1.85f) {
                moveTo(12f, 5.2f)
                curveTo(16.3f, 5.2f, 19.6f, 8.5f, 19.6f, 12.8f)
                curveTo(19.6f, 17.1f, 16.3f, 20.4f, 12f, 20.4f)
                curveTo(7.7f, 20.4f, 4.4f, 17.1f, 4.4f, 12.8f)
                curveTo(4.4f, 8.5f, 7.7f, 5.2f, 12f, 5.2f)
                close()
                moveTo(10f, 3f); lineTo(14f, 3f)
                moveTo(12f, 8.8f); lineTo(12f, 13f); lineTo(15.2f, 14.8f)
            }
        }
    }

    val PowerSavingMoon: ImageVector by lazy {
        strokeVector("LarkPowerSavingMoon") {
            strokePath(1.85f) {
                moveTo(18.4f, 14.8f)
                curveTo(17.1f, 15.5f, 15.5f, 15.8f, 13.8f, 15.5f)
                curveTo(10.1f, 14.9f, 7.6f, 11.3f, 8.3f, 7.6f)
                curveTo(8.6f, 6f, 9.4f, 4.6f, 10.6f, 3.6f)
                curveTo(6.6f, 4.2f, 3.8f, 7.8f, 4.2f, 12f)
                curveTo(4.6f, 16.6f, 8.6f, 20f, 13.2f, 19.8f)
                curveTo(15.6f, 19.7f, 17.6f, 18.4f, 19f, 16.6f)
            }
        }
    }

    val RepeatAll: ImageVector by lazy {
        strokeVector("LarkRepeatAll") {
            strokePath(1.85f) {
                moveTo(17f, 5.5f); lineTo(19.5f, 8f); lineTo(17f, 10.5f)
                moveTo(4.5f, 11.5f); lineTo(4.5f, 8f); lineTo(19.5f, 8f)
                moveTo(7f, 18.5f); lineTo(4.5f, 16f); lineTo(7f, 13.5f)
                moveTo(19.5f, 12.5f); lineTo(19.5f, 16f); lineTo(4.5f, 16f)
            }
        }
    }

    val RepeatOne: ImageVector by lazy {
        strokeVector("LarkRepeatOne") {
            strokePath(1.85f) {
                moveTo(17f, 5.5f); lineTo(19.5f, 8f); lineTo(17f, 10.5f)
                moveTo(4.5f, 11.5f); lineTo(4.5f, 8f); lineTo(19.5f, 8f)
                moveTo(7f, 18.5f); lineTo(4.5f, 16f); lineTo(7f, 13.5f)
                moveTo(19.5f, 12.5f); lineTo(19.5f, 16f); lineTo(4.5f, 16f)
                moveTo(11.3f, 10.7f); lineTo(12.3f, 9.8f); lineTo(12.3f, 14.3f)
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        strokeVector("LarkShuffle") {
            strokePath(1.85f) {
                moveTo(4.5f, 7f); lineTo(8.5f, 7f); lineTo(15.5f, 17f); lineTo(19.5f, 17f)
                moveTo(4.5f, 17f); lineTo(8.5f, 17f); lineTo(11.2f, 13.2f)
                moveTo(13.8f, 9.8f); lineTo(15.5f, 7f); lineTo(19.5f, 7f)
                moveTo(17.5f, 5f); lineTo(19.8f, 7f); lineTo(17.5f, 9.2f)
                moveTo(17.5f, 15f); lineTo(19.8f, 17f); lineTo(17.5f, 19.2f)
            }
        }
    }

    val DragGrip: ImageVector by lazy {
        strokeVector("LarkDragGrip") {
            strokePath(1.9f) {
                moveTo(6f, 9.5f); lineTo(18f, 9.5f)
                moveTo(6f, 14.5f); lineTo(18f, 14.5f)
            }
        }
    }

    val MusicClef: ImageVector by lazy {
        strokeVector("LarkMusicClef") {
            strokePath(1.85f) {
                moveTo(9.5f, 17.5f); lineTo(9.5f, 5.5f); lineTo(18.5f, 4f); lineTo(18.5f, 15.5f)
                moveTo(9.5f, 17.5f); arcTo(2.4f, 2.2f, 0f, true, true, 9.49f, 17.4f)
                moveTo(18.5f, 15.5f); arcTo(2.4f, 2.2f, 0f, true, true, 18.49f, 15.4f)
            }
        }
    }

    val VolumeHud: ImageVector by lazy {
        strokeVector("LarkVolumeHud", autoMirror = true) {
            strokePath(1.85f) {
                moveTo(4.2f, 9.8f); lineTo(7.8f, 9.8f); lineTo(12.8f, 5.5f); lineTo(12.8f, 18.5f); lineTo(7.8f, 14.2f); lineTo(4.2f, 14.2f); close()
                moveTo(16.2f, 8.6f); curveTo(17.6f, 10f, 17.6f, 14f, 16.2f, 15.4f)
                moveTo(18.8f, 6.2f); curveTo(21.2f, 9.2f, 21.2f, 14.8f, 18.8f, 17.8f)
            }
        }
    }

    val BrightnessHud: ImageVector by lazy {
        strokeVector("LarkBrightnessHud") {
            strokePath(1.85f) {
                moveTo(12f, 8.2f); arcTo(3.8f, 3.8f, 0f, true, true, 11.99f, 8.2f); close()
                moveTo(12f, 3.4f); lineTo(12f, 5.2f)
                moveTo(12f, 18.8f); lineTo(12f, 20.6f)
                moveTo(3.4f, 12f); lineTo(5.2f, 12f)
                moveTo(18.8f, 12f); lineTo(20.6f, 12f)
                moveTo(5.9f, 5.9f); lineTo(7.2f, 7.2f)
                moveTo(16.8f, 16.8f); lineTo(18.1f, 18.1f)
                moveTo(18.1f, 5.9f); lineTo(16.8f, 7.2f)
                moveTo(7.2f, 16.8f); lineTo(5.9f, 18.1f)
            }
        }
    }

    val BassSpeaker: ImageVector by lazy {
        strokeVector("LarkBassSpeaker") {
            strokePath(1.85f) {
                moveTo(6f, 3.8f); lineTo(18f, 3.8f); lineTo(18f, 20.2f); lineTo(6f, 20.2f); close()
                moveTo(12f, 10.6f); arcTo(3.4f, 3.4f, 0f, true, true, 11.99f, 10.6f); close()
            }
            filledPath {
                moveTo(12f, 6.2f); arcTo(1.2f, 1.2f, 0f, true, true, 11.99f, 6.2f); close()
            }
        }
    }

    val VocalMic: ImageVector by lazy {
        strokeVector("LarkVocalMic") {
            strokePath(1.85f) {
                moveTo(9.2f, 7f)
                curveTo(9.2f, 5.3f, 10.5f, 4f, 12f, 4f)
                curveTo(13.5f, 4f, 14.8f, 5.3f, 14.8f, 7f)
                lineTo(14.8f, 11.4f)
                curveTo(14.8f, 13.1f, 13.5f, 14.4f, 12f, 14.4f)
                curveTo(10.5f, 14.4f, 9.2f, 13.1f, 9.2f, 11.4f)
                close()
                moveTo(6.2f, 11.6f); curveTo(6.2f, 15f, 8.8f, 17.4f, 12f, 17.4f); curveTo(15.2f, 17.4f, 17.8f, 15f, 17.8f, 11.6f)
                moveTo(12f, 17.4f); lineTo(12f, 20.4f)
            }
        }
    }

    val TrebleSpark: ImageVector by lazy {
        strokeVector("LarkTrebleSpark") {
            strokePath(1.85f) {
                moveTo(12f, 3.5f); lineTo(13.8f, 9.4f); lineTo(19.5f, 11.5f); lineTo(13.8f, 13.6f); lineTo(12f, 19.5f); lineTo(10.2f, 13.6f); lineTo(4.5f, 11.5f); lineTo(10.2f, 9.4f); close()
            }
        }
    }

    val ClassicPiano: ImageVector by lazy {
        strokeVector("LarkClassicPiano") {
            strokePath(1.85f) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(9.3f, 5f); lineTo(9.3f, 19f)
                moveTo(14.7f, 5f); lineTo(14.7f, 19f)
                moveTo(8f, 5f); lineTo(8f, 12.5f)
                moveTo(16f, 5f); lineTo(16f, 12.5f)
            }
        }
    }
}
