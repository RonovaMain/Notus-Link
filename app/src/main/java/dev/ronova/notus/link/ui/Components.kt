package dev.ronova.notus.link.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.ConnState
import dev.ronova.notus.link.R
import java.text.DateFormat
import java.util.Date

/** The Notus icon (the same artwork as the launcher icon), drawn from paths so it stays sharp at any size. */
@Composable
fun NotusLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 1024f
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFF0B0F19), Color(0xFF171E36)), start = Offset.Zero, end = Offset(this.size.width, this.size.height)),
            size = Size(1024f * s, 1024f * s),
            cornerRadius = CornerRadius(232f * s, 232f * s),
        )
        val wave = Brush.linearGradient(
            listOf(Color.White, Color(0xFF93C5FD)),
            start = Offset(240f * s, 240f * s),
            end = Offset(784f * s, 784f * s),
        )
        val upper = Path().apply {
            moveTo(256f * s, 440f * s)
            cubicTo(256f * s, 320.7f * s, 352.7f * s, 224f * s, 472f * s, 224f * s)
            lineTo(768f * s, 224f * s)
            cubicTo(768f * s, 343.3f * s, 671.3f * s, 440f * s, 552f * s, 440f * s)
            lineTo(256f * s, 440f * s)
            close()
        }
        val lower = Path().apply {
            moveTo(768f * s, 584f * s)
            cubicTo(768f * s, 703.3f * s, 671.3f * s, 800f * s, 552f * s, 800f * s)
            lineTo(256f * s, 800f * s)
            cubicTo(256f * s, 680.7f * s, 352.7f * s, 584f * s, 472f * s, 584f * s)
            lineTo(768f * s, 584f * s)
            close()
        }
        drawPath(upper, wave)
        drawPath(lower, wave, alpha = 0.72f)
    }
}

@Composable
fun stateColor(s: ConnState): Color = when (s) {
    ConnState.ONLINE -> Color(0xFF2FBF71)
    ConnState.CHECKING -> Color(0xFFF5A524)
    ConnState.OFFLINE, ConnState.AUTH, ConnState.CERT -> Color(0xFFE5484D)
    ConnState.NONE -> LocalPalette.current.muted
}

@Composable
fun stateText(s: ConnState): String = when (s) {
    ConnState.ONLINE -> stringResource(R.string.state_online)
    ConnState.CHECKING -> stringResource(R.string.state_checking)
    ConnState.OFFLINE -> stringResource(R.string.state_offline)
    ConnState.AUTH -> stringResource(R.string.state_auth)
    ConnState.CERT -> stringResource(R.string.state_cert)
    ConnState.NONE -> stringResource(R.string.state_none)
}

@Composable
fun StatusDot(color: Color, size: Dp = 9.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

/** Accent fill for the send button: a gradient on gradient themes (Aurora), a plain colour otherwise. */
@Composable
fun accentBrush(): Brush {
    val a = LocalAccent.current
    return if (a.grad.size >= 2) Brush.horizontalGradient(a.grad) else SolidColor(a.accent)
}

fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

fun toast(context: Context, text: String) {
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}

fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        // no browser installed
    }
}
