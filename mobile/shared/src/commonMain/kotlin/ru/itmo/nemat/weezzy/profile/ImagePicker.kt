package ru.itmo.nemat.weezzy.profile

import androidx.compose.runtime.Composable

@Composable
expect fun rememberImagePicker(onResult: (Result<PickedImage>) -> Unit): () -> Unit
