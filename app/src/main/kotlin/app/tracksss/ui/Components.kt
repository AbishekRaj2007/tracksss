package app.tracksss.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money

/** The bar at the bottom. Only the main screens show it. */
enum class Tab(val label: Int, val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    PAYMENTS(R.string.all_payments, R.drawable.ic_list),
    PEOPLE(R.string.tab_people, R.drawable.ic_people),
    TRENDS(R.string.trends_title, R.drawable.ic_trends)
}

@Composable
fun Tabs(current: Tab, onOpen: (Tab) -> Unit) {
    // Four labels share the width, so they stop growing before the longest one would be cut off.
    val labelSize = with(LocalDensity.current) { (12.dp * fontScale.coerceAtMost(LARGEST_TAB_TEXT)).toSp() }
    val colors = MaterialTheme.colorScheme
    NavigationBar(containerColor = colors.surfaceContainer, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == current,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.primary,
                    selectedTextColor = colors.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = colors.onSurfaceVariant,
                    unselectedTextColor = colors.onSurfaceVariant
                ),
                onClick = { onOpen(tab) },
                icon = {
                    val fill = if (tab == current) colors.primaryContainer else Color.Transparent
                    Box(
                        Modifier.background(
                            fill,
                            MaterialTheme.shapes.small
                        ).padding(horizontal = 14.dp, vertical = 3.dp)
                    ) {
                        Icon(painterResource(tab.icon), contentDescription = null)
                    }
                },
                label = { Text(stringResource(tab.label), fontSize = labelSize, maxLines = 1) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenFrame(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    tabs: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    navigationIconContentColor = MaterialTheme.colorScheme.primary,
                    actionIconContentColor = MaterialTheme.colorScheme.primary
                ),
                title = {
                    Text(
                        title,
                        style = if (onBack == null) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                        }
                    }
                },
                actions = actions
            )
        },
        bottomBar = tabs,
        floatingActionButton = floatingActionButton,
        content = content
    )
}

/** A scrolling page of fields that stays clear of the keyboard. */
@Composable
fun FormColumn(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content
    )
}

/** The one action that finishes a screen. */
@Composable
fun MainButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    ) {
        Text(text)
    }
}

/** A group of things that belong together. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.large
    val border = BorderStroke(edge, MaterialTheme.colorScheme.outlineVariant)
    val inside = @Composable { Column(modifier = Modifier.fillMaxWidth(), content = content) }
    if (onClick == null) {
        Surface(modifier = modifier.fillMaxWidth(), shape = shape, border = border, color = color, content = inside)
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            border = border,
            color = color,
            content = inside
        )
    }
}

@Composable
fun <T> EntryGroup(entries: List<T>, row: @Composable (T) -> Unit) {
    if (entries.isEmpty()) return
    Column(Modifier.fillMaxWidth()) {
        entries.forEach { row(it) }
    }
}

@Composable
fun SummaryPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val background = MaterialTheme.colorScheme.surfaceContainer
    val wash = Brush.linearGradient(listOf(LedgerColors.violet, background))
    Column(modifier.fillMaxWidth().background(wash, MaterialTheme.shapes.large), content = content)
}

@Composable
fun EmptyPanel(text: String, icon: Int) {
    Panel(Modifier.padding(panelPadding)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Space around a panel in a list of panels. */
val panelPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

/** The first letter of a name in a tile, which makes a long list quicker to scan. Not for screen readers. */
@Composable
fun Initial(name: String, tint: Color = MaterialTheme.colorScheme.primary) {
    val letter = name.firstOrNull(Char::isLetterOrDigit)?.uppercase() ?: "₹"
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .background(tint.copy(alpha = 0.22f), MaterialTheme.shapes.small)
            .clearAndSetSemantics {}
    ) {
        // Sized in dp, because the tile doesn't grow with the text either.
        val size = with(LocalDensity.current) { 16.dp.toSp() }
        Text(letter, color = tint, fontSize = size, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * One line in a list: a payment, a person or a loan.
 *
 * Keep the sign or direction label visible alongside the colour.
 */
@Composable
fun EntryRow(
    title: String,
    detail: String,
    amount: String,
    amountColor: Color,
    leading: @Composable () -> Unit = { Initial(title, amountColor) },
    onClick: () -> Unit
) {
    val isLarge = LocalDensity.current.fontScale >= LARGE_TEXT || amount.length > 12
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Large text needs the whole width: no circle, and the amount on its own line.
        if (!isLarge) leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isLarge) EntryAmount(amount, amountColor)
        }
        if (!isLarge) EntryAmount(amount, amountColor)
    }
}

@Composable
private fun EntryAmount(amount: String, amountColor: Color) {
    Text(
        amount,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = amountColor
    )
}

/** Where the user types an amount in rupees. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: Int, modifier: Modifier = Modifier) {
    LedgerField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        isError = value.isNotBlank() && parseAmount(value) == null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth()
    )
}

/** For a [androidx.compose.material3.ListItem] inside a [Panel], so the panel's colour shows through. */
@Composable
fun panelRowColors(): ListItemColors = ListItemDefaults.colors(containerColor = Color.Transparent)

/** What a screen is about, at the top of it: a large amount, whose it is, and a few facts. */
@Composable
fun AmountHeader(amount: String, name: String, vararg facts: String?, tint: Color = LedgerColors.transfer) {
    SummaryPanel {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth().padding(20.dp).semantics(mergeDescendants = true) {}
        ) {
            Text(name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(amount, color = tint, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            facts.filterNotNull().forEach {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A label with its amount beneath it. */
@Composable
fun LabelledAmount(label: String, amount: Money, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(amount.rupees(), color = tint, style = MaterialTheme.typography.titleLarge)
    }
}

private const val LARGE_TEXT = 1.5f
private const val LARGEST_TAB_TEXT = 1.4f
