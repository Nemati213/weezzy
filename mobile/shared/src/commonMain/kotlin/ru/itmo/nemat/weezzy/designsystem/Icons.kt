package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object WeezzyIcons {
    val People: ImageVector by lazy {
        icon(
            "People",
            "M7,6h7a4,4 0 0 1 4,4v7a4,4 0 0 1 -4,4h-7a4,4 0 0 1 -4,-4v-7a4,4 0 0 1 4,-4z" +
                "M7,3h10a4,4 0 0 1 4,4v10" +
                "M8.4,12a2.1,2.1 0 1 0 4.2,0a2.1,2.1 0 1 0 -4.2,0z" +
                "M6.5,18c1,-3 7,-3 8,0",
        )
    }

    val Teams: ImageVector by lazy {
        icon(
            "Teams",
            "M6,8a4,4 0 1 0 8,0a4,4 0 1 0 -8,0z" +
                "M2.5,20c0,-3.4 3.4,-5.4 7.5,-5.4s7.5,2 7.5,5.4z" +
                "M16.5,4.5a3.7,3.7 0 0 1 0,7.1" +
                "M19,15c2,0.9 2.8,2.5 2.8,4.7",
        )
    }

    val Lunch: ImageVector by lazy {
        icon(
            "Lunch",
            "M2,11h20a10.5,10 0 0 1 -20,0z" +
                "M6,11l1,-8" +
                "M10.5,11L14,3" +
                "M5,7h7",
        )
    }

    val Profile: ImageVector by lazy {
        icon(
            "Profile",
            "M7.7,7.5a4.3,4.3 0 1 0 8.6,0a4.3,4.3 0 1 0 -8.6,0z" +
                "M4,20.7c0,-4 3.4,-6 8,-6s8,2 8,6z",
        )
    }

    val Like: ImageVector by lazy {
        icon(
            "Like",
            "M12,20.8L4,13c-5.8,-6 2.6,-14 8,-7.5 5.4,-6.5 13.8,1.5 8,7.5z",
        )
    }

    val Pass: ImageVector by lazy {
        icon("Pass", "M5,5l14,14M19,5L5,19")
    }

    val Undo: ImageVector by lazy {
        icon("Undo", "M4,4v6h6M4,10a8.3,8.3 0 1 1 1,7")
    }

    val Search: ImageVector by lazy {
        icon("Search", "M3.8,10.6a6.8,6.8 0 1 0 13.6,0a6.8,6.8 0 1 0 -13.6,0zM15.6,15.6L20.7,20.7")
    }

    val Forward: ImageVector by lazy {
        icon("Forward", "M9,6l6,6 -6,6")
    }

    val Back: ImageVector by lazy {
        icon("Back", "M10,5l-7,7 7,7M3,12h18")
    }

    val Check: ImageVector by lazy {
        icon("Check", "M3,12l6,6L21,6")
    }

    val Matches: ImageVector by lazy {
        icon(
            "Matches",
            "M21.5,11.6a9.3,9.3 0 0 1 -9.5,9.1c-1.6,0 -3,-0.3 -4.4,-1L2,21l1.5,-5" +
                "A9.1,9.1 0 0 1 2.4,11.6a9.6,9.2 0 0 1 19.1,0z",
            "M8,11.8h0.1M12,11.8h0.1M16,11.8h0.1" to 2.65f,
        )
    }

    val Logo: ImageVector by lazy {
        val letterE = PathFillType.EvenOdd
        ImageVector.Builder(
            name = "Logo",
            defaultWidth = 90.dp,
            defaultHeight = 20.dp,
            viewportWidth = 334f,
            viewportHeight = 74f,
        ).apply {
            logoPath(
                "M10.84,3L29.84,3L27.41,31L38.84,3L56.84,3L55.41,31L65.84,3L83.84,3" +
                    "L59.92,53L39.92,53L40.88,28L29.92,53L9.92,53Z",
            )
            logoPath(
                "M125.93,34L92.93,34C92.14,39 94.66,42 99.66,42C103.66,42 105.82,41 107.3,38" +
                    "L125.3,38C121.71,48 110.76,54 96.76,54C80.76,54 72.19,45 74.88,28" +
                    "C77.57,11 90,2 106,2C124,2 131.1,14 125.93,34Z" +
                    "M94.67,23L109.67,23C110.47,18 107.94,15 103.94,15C98.94,15 95.47,18 94.67,23Z",
                letterE,
            )
            logoPath(
                "M177.93,34L144.93,34C144.14,39 146.66,42 151.66,42C155.66,42 157.82,41 159.3,38" +
                    "L177.3,38C173.71,48 162.76,54 148.76,54C132.76,54 124.19,45 126.88,28" +
                    "C129.57,11 142,2 158,2C176,2 183.1,14 177.93,34Z" +
                    "M146.67,23L161.67,23C162.47,18 159.94,15 155.94,15C150.94,15 147.47,18 146.67,23Z",
                letterE,
            )
            logoPath(
                "M183.84,3L229.84,3L227.78,16L202.3,38L224.3,38L221.92,53L174.92,53" +
                    "L176.98,40L202.47,18L181.47,18Z",
            )
            logoPath(
                "M231.84,3L277.84,3L275.78,16L250.3,38L272.3,38L269.92,53L222.92,53" +
                    "L224.98,40L250.47,18L229.47,18Z",
            )
            logoPath(
                "M278.84,3L298.84,3L299.25,32L312.84,3L332.84,3L300.97,59" +
                    "C295.39,69 287.91,72 276.91,72L264.91,72L267.13,58L276.13,58" +
                    "C281.13,58 283.45,56 283.92,53Z",
            )
        }.build()
    }

    private fun ImageVector.Builder.logoPath(
        pathData: String,
        fillType: PathFillType = PathFillType.NonZero,
    ) {
        addPath(
            pathData = addPathNodes(pathData),
            pathFillType = fillType,
            fill = SolidColor(Color.Black),
        )
    }

    private fun icon(
        name: String,
        pathData: String,
        vararg extraPaths: Pair<String, Float>,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        (listOf(pathData to ICON_STROKE) + extraPaths).forEach { (data, width) ->
            addPath(
                pathData = addPathNodes(data),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    private const val ICON_STROKE = 1.85f
}
