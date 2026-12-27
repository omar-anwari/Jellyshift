package com.omaranwari.jellyshift.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.omaranwari.jellyshift.R

/** It's a picture more than text, so the name doesn't grow with the text size. The mark with the name next to it, or just the mark when there's no room */
@Composable
fun Logo(size: Dp, modifier: Modifier = Modifier, showName: Boolean = true) {
    Row(modifier, Arrangement.spacedBy(size * 0.2f), Alignment.CenterVertically) {
        Image(painterResource(R.drawable.logo_mark), if (showName) null else "Jellyshift", Modifier.size(size))
        if (showName) {
            Text(
                "Jellyshift",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = with(LocalDensity.current) { (size * 0.82f).toSp() },
                    lineHeight = with(LocalDensity.current) { size.toSp() },
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.8).sp,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
