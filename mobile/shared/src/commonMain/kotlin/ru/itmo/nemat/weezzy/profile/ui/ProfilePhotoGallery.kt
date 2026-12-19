package ru.itmo.nemat.weezzy.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ru.itmo.nemat.weezzy.designsystem.WeezzyTheme
import ru.itmo.nemat.weezzy.profile.ProfileResponse
import ru.itmo.nemat.weezzy.profile.orderedPhotos

@Composable
fun ProfilePhotoGallery(
    profile: ProfileResponse,
    modifier: Modifier = Modifier.fillMaxWidth().aspectRatio(4f / 5f),
    shape: Shape = WeezzyTheme.shapes.large,
    indicatorTopPadding: Dp = 0.dp,
) {
    val photos = profile.orderedPhotos()
    var index by remember { mutableIntStateOf(0) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(WeezzyTheme.colors.surfaceContainerHigh)
            .pointerInput(photos.size) {
                detectTapGestures { tap ->
                    index = if (tap.x < size.width / 2) {
                        (index - 1).coerceAtLeast(0)
                    } else {
                        (index + 1).coerceAtMost((photos.size - 1).coerceAtLeast(0))
                    }
                }
            },
    ) {
        photos.getOrNull(index)?.let { photo ->
            AsyncImage(
                model = photo.downloadUrl,
                contentDescription = "Фото ${index + 1} из ${photos.size}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (photos.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(WeezzyTheme.spacing.sm)
                    .padding(top = indicatorTopPadding),
                horizontalArrangement = Arrangement.spacedBy(WeezzyTheme.spacing.xs),
            ) {
                repeat(photos.size) { position ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(WeezzyTheme.spacing.xs)
                            .clip(CircleShape)
                            .background(
                                if (position == index) {
                                    WeezzyTheme.photo.content
                                } else {
                                    WeezzyTheme.photo.inactive
                                }
                            ),
                    )
                }
            }
        }
    }
}
