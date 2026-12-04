package ru.itmo.nemat.weezzy.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

object WeezzyIcons {
    val People: ImageVector by lazy {
        icon(
            "People",
            "M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4z" +
                "M12,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z",
        )
    }

    val Teams: ImageVector by lazy {
        icon(
            "Teams",
            "M16,11c1.66,0 2.99,-1.34 2.99,-3S17.66,5 16,5c-1.66,0 -3,1.34 -3,3s1.34,3 3,3z" +
                "M8,11c1.66,0 2.99,-1.34 2.99,-3S9.66,5 8,5C6.34,5 5,6.34 5,8s1.34,3 3,3z" +
                "M8,13c-2.33,0 -7,1.17 -7,3.5L1,19h14v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z" +
                "M16,13c-0.29,0 -0.62,0.02 -0.97,0.05 1.16,0.84 1.97,1.97 1.97,3.45L17,19h6" +
                "v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z",
        )
    }

    val Lunch: ImageVector by lazy {
        icon(
            "Lunch",
            "M11,9L9,9L9,2L7,2v7L5,9L5,2L3,2v7c0,2.12 1.66,3.84 3.75,3.97L6.75,22h2.5v-9.03" +
                "C11.34,12.84 13,11.12 13,9L13,2h-2v7z" +
                "M16,6v8h2.5v8L21,22L21,2c-2.76,0 -5,2.24 -5,4z",
        )
    }

    val Profile: ImageVector by lazy {
        icon(
            "Profile",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2z" +
                "M12,5c1.66,0 3,1.34 3,3s-1.34,3 -3,3 -3,-1.34 -3,-3 1.34,-3 3,-3z" +
                "M12,19.2c-2.5,0 -4.71,-1.28 -6,-3.22 0.03,-1.99 4,-3.08 6,-3.08 " +
                "1.99,0 5.97,1.09 6,3.08 -1.29,1.94 -3.5,3.22 -6,3.22z",
        )
    }

    val Like: ImageVector by lazy {
        icon(
            "Like",
            "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3" +
                "c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5" +
                "c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z",
        )
    }

    val Pass: ImageVector by lazy {
        icon(
            "Pass",
            "M16.5,3c-0.96,0 -1.9,0.25 -2.73,0.69L12,9h3l-3,10 1,-9h-3l1.54,-5.39" +
                "C10.47,3.61 9.01,3 7.5,3 4.42,3 2,5.42 2,8.5c0,4.13 4.16,7.18 10,12.5" +
                "c5.47,-4.94 10,-8.26 10,-12.5C22,5.42 19.58,3 16.5,3z",
        )
    }

    private fun icon(name: String, pathData: String): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black)).build()
}
