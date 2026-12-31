package com.anikesh.anikhata.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anikesh.anikhata.App
import com.anikesh.anikhata.export.rs
import com.anikesh.anikhata.export.show
import com.anikesh.anikhata.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Reads from the book off the main thread, again whenever anything is saved. Null while loading. */
@Composable
fun <T> load(vararg keys: Any?, block: () -> T): T? {
    val version by App.repo.version.collectAsState()
    return produceState<T?>(null, version, *keys) { value = withContext(Dispatchers.IO) { block() } }.value
}

fun Long.shown(): String = if (App.prefs.hideAmounts) "₹ •••" else rs()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {},
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (back != null) IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Back", "वापस")) } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = bottom,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { pad ->
        val m = Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()
        Column(if (scroll) m.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp) else m, content = content)
    }
}

/** The main button of a form, always in reach above the keyboard. */
@Composable
fun BottomAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Button(onClick, Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp, 8.dp).heightIn(min = 52.dp), enabled = enabled, shape = MaterialTheme.shapes.medium) {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun Section(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, color = color, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text, error: String? = null, hint: String? = null,
    prefix: String? = null, lines: Int = 1, trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth().padding(top = 10.dp),
        label = { Text(label) }, singleLine = lines == 1, minLines = lines,
        prefix = prefix?.let { { Text(it) } }, trailingIcon = trailing, isError = error != null,
        supportingText = (error ?: hint)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
        shape = MaterialTheme.shapes.medium,
    )
}

@Composable
fun AmountField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, hint: String? = null) =
    Field(label, value, { v -> onChange(v.filter { it.isDigit() || it == '.' }.take(13)) }, modifier, KeyboardType.Decimal, error, hint, "₹ ")

/** ISO text in and out, so it survives in saved state. An empty value means "not set". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, min: LocalDate? = null, max: LocalDate? = LocalDate.now(), error: String? = null, hint: String? = null, clearable: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedTextField(
            if (value.isEmpty()) "" else LocalDate.parse(value).show(), {}, Modifier.fillMaxWidth().padding(top = 10.dp), readOnly = true,
            label = { Text(label) }, trailingIcon = { Icon(Icons.Filled.CalendarMonth, null) }, isError = error != null,
            supportingText = (error ?: hint)?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium,
        )
        Box(Modifier.matchParentSize().clickable(onClickLabel = t("Change date", "तारीख बदलें"), role = Role.Button) { open = true }.semantics { contentDescription = label })
    }
    if (open) PickDate(value.takeIf { it.isNotEmpty() }?.let(LocalDate::parse), min, max, { open = false }, if (clearable) ({ onChange(""); open = false }) else null) { onChange(it.toString()); open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(value: LocalDate?, min: LocalDate? = null, max: LocalDate? = null, onDismiss: () -> Unit, onClear: (() -> Unit)? = null, onPick: (LocalDate) -> Unit) {
    fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = 1990..(max?.year ?: (LocalDate.now().year + 30)),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = day(utcTimeMillis).let { (min == null || it >= min) && (max == null || it <= max) }
        },
    )
    DatePickerDialog(onDismiss, {
        TextButton({ state.selectedDateMillis?.let { onPick(day(it)) } }) { Text(t("Set date", "तारीख चुनें")) }
    }, dismissButton = {
        if (onClear != null) TextButton(onClear) { Text(t("Remove", "हटाएं")) }
        TextButton(onDismiss) { Text(t("Cancel", "रद्द करें")) }
    }) { DatePicker(state) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    FlowRow(modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
    }
}

@Composable
fun Toggle(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Hint(sub)
        }
        Switch(on, onChange)
    }
}

/** One ruled line of the book: who or what on the left, the amount on the right. */
@Composable
fun Line(
    title: String, sub: String = "", amount: String = "", amountSub: String = "", amountColor: Color = Color.Unspecified, subColor: Color = Color.Unspecified,
    struck: Boolean = false, lead: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 60.dp).padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lead != null) { lead(); Spacer(Modifier.width(12.dp)) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = subColor.takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (amount.isNotEmpty()) Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                Text(amount, style = MaterialTheme.typography.titleMedium, color = amountColor, textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                if (amountSub.isNotEmpty()) Text(amountSub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun Fact(label: String, value: String, color: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Hint(label, Modifier.weight(1f))
        Text(value, Modifier.padding(start = 12.dp), color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Figure(label: String, value: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Hint(label)
        Text(value, color = color, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth().padding(top = 12.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(16.dp), content = content) }

@Composable
fun Confirm(title: String, body: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismiss, { TextButton({ onDismiss(); onYes() }) { Text(yes) } },
    dismissButton = { TextButton(onDismiss) { Text(t("Cancel", "रद्द करें")) } }, title = { Text(title) }, text = { Text(body) },
)

@Composable
fun BigIconButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Language of the texts sent to customers, remembered for the next one. */
@Composable
fun MessageLanguage(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Hint(t("Message language", "मैसेज की भाषा"), Modifier.weight(1f))
        Choices(listOf(false, true), App.prefs.messageHindi, { if (it) "हिन्दी" else "English" }) { App.prefs.messageLang = if (it) "hi" else "en" }
    }
}

/** Decodes at about the size it is shown, so a folder of photos stays light. */
@Composable
fun rememberPicture(file: File, target: Int): ImageBitmap? = produceState<ImageBitmap?>(null, file.path) {
    value = withContext(Dispatchers.IO) { decode(file, target)?.asImageBitmap() }
}.value

fun decode(file: File, target: Int): android.graphics.Bitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, o)
    var sample = 1
    while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= target) sample *= 2
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val turn = when (android.media.ExifInterface(file.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    if (turn == 0f) bmp else android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
}.getOrNull()

@Composable
fun Avatar(name: String, photoId: String, size: Dp = 40.dp, file: File? = if (photoId.isEmpty()) null else App.repo.file(photoId)) {
    val pic = file?.let { rememberPicture(it, 200) }
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), Alignment.Center) {
        if (pic != null) Image(pic, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(name.trim().take(1).uppercase(), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
    }
}
