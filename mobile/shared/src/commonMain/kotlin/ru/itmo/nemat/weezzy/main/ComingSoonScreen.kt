package ru.itmo.nemat.weezzy.main

import androidx.compose.runtime.Composable
import ru.itmo.nemat.weezzy.designsystem.WeezzyHeader
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessage
import ru.itmo.nemat.weezzy.designsystem.WeezzyMessageKind
import ru.itmo.nemat.weezzy.designsystem.WeezzyScreen

@Composable
fun ComingSoonScreen(title: String, description: String) {
    WeezzyScreen {
        WeezzyHeader(title = title)
        WeezzyMessage(description, kind = WeezzyMessageKind.INFO)
    }
}
