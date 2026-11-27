package com.astra.recorder.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.astra.recorder.ui.theme.*

val LocalOpenDrawer = staticCompositionLocalOf<() -> Unit> { {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val openDrawer = LocalOpenDrawer.current
    Scaffold(
        containerColor = AstraBlack,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
                    }
                },
                actions = {
                    IconButton(onClick = openDrawer) { Icon(Icons.Default.Menu, contentDescription = "منو") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AstraBlack,
                    titleContentColor = AstraWhite,
                    navigationIconContentColor = AstraWhite,
                    actionIconContentColor = AstraPurpleLight
                )
            )
        }
    ) { pad ->
        Column(
            modifier = Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
fun SectionCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AstraSurface)
            .border(1.dp, AstraOutline, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (title != null) Text(title, color = AstraPurpleLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        content()
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) AstraWhite else AstraMuted, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = AstraMuted, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = AstraPurple,
                checkedThumbColor = AstraWhite,
                uncheckedTrackColor = AstraSurfaceHigh,
                uncheckedThumbColor = AstraMuted,
                uncheckedBorderColor = AstraOutline
            )
        )
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, label: String, enabled: Boolean = true, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = if (enabled) AstraWhite else AstraMuted, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(label, color = AstraPurpleLight, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = AstraPurpleLight,
                activeTrackColor = AstraPurple,
                inactiveTrackColor = AstraOutline
            )
        )
    }
}

@Composable
fun ChoiceRow(label: String, selected: Boolean, enabled: Boolean = true, note: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = AstraPurpleLight, unselectedColor = AstraMuted)
        )
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(label, color = if (enabled) AstraWhite else AstraMuted, fontSize = 15.sp)
            if (note != null) Text(note, color = AstraAmber, fontSize = 12.sp)
        }
    }
}

@Composable
fun StatusChip(text: String, color: Color) {
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
fun NoteText(text: String, color: Color = AstraMuted) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = AstraMuted, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = AstraWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun AstraLogo(logoSize: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(logoSize)) {
        val c = center
        val half = size.minDimension / 2f
        val r = half * 0.78f
        drawCircle(
            brush = Brush.radialGradient(listOf(AstraPurple.copy(alpha = 0.5f), Color.Transparent), center = c, radius = half),
            radius = half,
            center = c
        )
        drawCircle(color = AstraBlack, radius = r, center = c)
        drawCircle(color = AstraPurpleLight, radius = r, center = c, style = Stroke(width = r * 0.1f))
        val body = Color(0xFFEDE9FE)
        drawRoundRect(
            color = body,
            topLeft = Offset(c.x - r * 0.46f, c.y - r * 0.27f),
            size = Size(r * 0.58f, r * 0.54f),
            cornerRadius = CornerRadius(r * 0.08f)
        )
        val lens = Path().apply {
            moveTo(c.x + r * 0.18f, c.y - r * 0.07f)
            lineTo(c.x + r * 0.46f, c.y - r * 0.22f)
            lineTo(c.x + r * 0.46f, c.y + r * 0.22f)
            lineTo(c.x + r * 0.18f, c.y + r * 0.07f)
            close()
        }
        drawPath(lens, body)
    }
}
