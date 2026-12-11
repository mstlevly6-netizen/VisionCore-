package com.visioncore.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.visioncore.app.R

@Composable
fun BlueEyeLogo(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    Image(
        painter = painterResource(id = R.drawable.ic_vision_eye),
        contentDescription = "Vision Core Logo",
        modifier = modifier.size(size)
    )
}
