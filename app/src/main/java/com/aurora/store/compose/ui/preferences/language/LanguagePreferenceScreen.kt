/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.preferences.language

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aurora.extensions.scrollsAsOneRow
import com.aurora.store.R
import com.aurora.store.compose.composable.SectionHeader
import com.aurora.store.compose.composable.TopAppBar
import com.aurora.store.compose.composition.LocalUI
import com.aurora.store.compose.composition.UI
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.viewmodel.preferences.LanguageViewModel
import java.util.Locale

@Composable
fun LanguagePreferenceScreen(
    viewModel: LanguageViewModel = hiltViewModel(),
    onNavigateTo: (Destination) -> Unit = {}
) {
    val languages by viewModel.languages.collectAsStateWithLifecycle()
    val available by viewModel.available.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val searchState = rememberTextFieldState(query)
    // With a D-pad, focus passes the search field on the way to the languages, and a keyboard
    // popping up there would cover half the screen. It opens on a tap or on OK instead.
    var showKeyboard by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val clearFocus = remember { FocusRequester() }
    // The field itself or its clear button, which gets its key events through the field as well
    var isSearchFocused by remember { mutableStateOf(false) }
    var isClearFocused by remember { mutableStateOf(false) }
    val towardsSearch = when (LocalLayoutDirection.current) {
        LayoutDirection.Ltr -> Key.DirectionLeft
        LayoutDirection.Rtl -> Key.DirectionRight
    }
    val inputModeManager = LocalInputModeManager.current
    // A language added with the D-pad or a keyboard, which takes focus once it shows
    var focusAfterAdd by remember { mutableStateOf<String?>(null) }
    // The language that takes the place of one removed with the D-pad or a keyboard, whose
    // remove button then takes focus, rather than focus jumping back to the top
    var focusAfterRemove by remember { mutableStateOf<String?>(null) }
    val primaryChanged by viewModel.primaryChanged.collectAsStateWithLifecycle()

    val resources = LocalResources.current
    val focusManager = LocalFocusManager.current
    val snackBarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    // The language picked up with the D-pad or a keyboard, see moveKeys
    var movingKey by remember { mutableStateOf<String?>(null) }

    // Back puts a picked up language down instead of leaving. The key event never reaches the
    // row: with predictive back, Android hands Back to the back callbacks before the views.
    BackHandler(enabled = movingKey != null) { movingKey = null }

    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }.collect(viewModel::search)
    }

    // Lazy lists only compose what they show, so scroll to the added language first
    LaunchedEffect(languages) {
        val index = languages.indexOfFirst { keyOf(it) == focusAfterAdd }
        if (index >= 0) listState.scrollToItem(FIRST_LANGUAGE_ITEM + index)
    }

    fun restart() {
        viewModel.applyAppLanguage()
        onNavigateTo(Destination.Splash())
    }

    // On TV the D-pad can't reach a snackbar below a long list, so the top bar offers the
    // restart there, a few presses up from the languages, and the snackbar only explains it.
    val isTv = LocalUI.current == UI.TV
    LaunchedEffect(primaryChanged) {
        if (!primaryChanged) return@LaunchedEffect
        val result = snackBarHostState.showSnackbar(
            message = resources.getString(R.string.force_restart_snack),
            actionLabel = if (isTv) null else resources.getString(R.string.action_restart),
            duration = SnackbarDuration.Indefinite
        )
        if (result == SnackbarResult.ActionPerformed) restart()
    }

    fun onDrag(delta: Float) {
        val key = draggedKey ?: return
        dragOffset += delta
        val items = listState.layoutInfo.visibleItemsInfo
        val dragged = items.firstOrNull { it.key == key } ?: return
        val center = dragged.offset + dragOffset + dragged.size / 2
        val target = items.firstOrNull { item ->
            item.key != key &&
                (item.key as? String)?.startsWith(KEY_PREFIX) == true &&
                center.toInt() in item.offset until item.offset + item.size
        } ?: return
        val from = languages.indexOfFirst { keyOf(it) == key }
        val to = languages.indexOfFirst { keyOf(it) == target.key }
        if (from < 0 || to < 0) return
        dragOffset += dragged.offset - target.offset
        viewModel.move(from, to)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackBarHostState) },
        topBar = {
            TopAppBar(
                title = stringResource(R.string.title_languages),
                actions = {
                    if (isTv && primaryChanged) {
                        TextButton(onClick = ::restart) {
                            Text(text = stringResource(R.string.action_restart))
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            state = listState
        ) {
            item(key = "search") {
                TextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dimensionResource(R.dimen.spacing_medium))
                        .onFocusChanged {
                            isSearchFocused = it.isFocused
                            if (!it.isFocused) showKeyboard = false
                        }
                        // The clear button lies inside the field, where focus search never looks
                        .focusRequester(searchFocus)
                        .focusProperties { if (searchState.text.isNotEmpty()) end = clearFocus }
                        .onPreviewKeyEvent { event ->
                            // From the clear button back to the text, which would otherwise take
                            // the key to move its cursor
                            if (isClearFocused && event.key == towardsSearch) {
                                if (event.type == KeyEventType.KeyDown) searchFocus.requestFocus()
                                return@onPreviewKeyEvent true
                            }
                            val isOk = event.key == Key.DirectionCenter ||
                                event.key == Key.Enter ||
                                event.key == Key.NumPadEnter
                            if (!isOk || !isSearchFocused || showKeyboard) {
                                return@onPreviewKeyEvent false
                            }
                            // Changed options restart the input session, now with the keyboard
                            if (event.type == KeyEventType.KeyUp) showKeyboard = true
                            true
                        },
                    state = searchState,
                    placeholder = { Text(stringResource(R.string.language_search_hint)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_search),
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (searchState.text.isNotEmpty()) {
                            IconButton(
                                modifier = Modifier
                                    .focusRequester(clearFocus)
                                    .onFocusChanged { isClearFocused = it.isFocused },
                                onClick = {
                                    searchState.clearText()
                                    // The button disappears with the text
                                    searchFocus.requestFocus()
                                }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_cancel),
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                        showKeyboardOnFocus = showKeyboard
                    ),
                    onKeyboardAction = { focusManager.clearFocus() },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
            }

            if (query.isBlank()) {
                item(key = "header-selected") {
                    SectionHeader(title = stringResource(R.string.language_selected))
                }
                itemsIndexed(items = languages, key = { _, locale ->
                    keyOf(locale)
                }) { index, locale ->
                    val key = keyOf(locale)
                    val isDragged = draggedKey == key
                    val isMoving = movingKey == key
                    val rowFocus = remember { FocusRequester() }
                    val removeFocus = remember { FocusRequester() }
                    val bringIntoView = remember { BringIntoViewRequester() }
                    val interactionSource = remember { MutableInteractionSource() }
                    LaunchedEffect(index, isMoving) { if (isMoving) bringIntoView.bringIntoView() }
                    LaunchedEffect(Unit) {
                        if (focusAfterAdd != key) return@LaunchedEffect
                        focusAfterAdd = null
                        withFrameNanos { }
                        rowFocus.requestFocus()
                    }
                    LaunchedEffect(languages.size) {
                        if (focusAfterRemove != key) return@LaunchedEffect
                        focusAfterRemove = null
                        withFrameNanos { }
                        // The last language left can't be removed and has no button
                        val target = if (languages.size > 1) removeFocus else rowFocus
                        target.requestFocus()
                    }
                    ListItem(
                        modifier = Modifier
                            // Moving to the remove button kept the list from scrolling a bit
                            .scrollsAsOneRow()
                            .zIndex(if (isDragged) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragged) dragOffset else 0f }
                            // Dragging needs touch. With the D-pad or a keyboard, OK picks the
                            // language up, up and down move it, OK or Back put it down again.
                            .bringIntoViewRequester(bringIntoView)
                            .focusRequester(rowFocus)
                            // The remove button lies inside the row, where focus search from
                            // the row never looks
                            .focusProperties { if (languages.size > 1) end = removeFocus }
                            .onFocusChanged { if (!it.isFocused && isMoving) movingKey = null }
                            .onKeyEvent { event ->
                                moveKeys(event, isMoving) { action ->
                                    when (action) {
                                        MoveKey.TOGGLE -> movingKey = if (isMoving) null else key
                                        MoveKey.DROP -> movingKey = null
                                        MoveKey.UP, MoveKey.DOWN -> {
                                            val from = languages.indexOfFirst { keyOf(it) == key }
                                            val to = from + if (action == MoveKey.UP) -1 else 1
                                            if (from >= 0 && to in languages.indices) {
                                                viewModel.move(from, to)
                                            }
                                        }
                                    }
                                }
                            }
                            .focusable(interactionSource = interactionSource)
                            .indication(interactionSource, LocalIndication.current)
                            .pointerInput(key) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedKey = key
                                        dragOffset = 0f
                                    },
                                    onDragEnd = { draggedKey = null },
                                    onDragCancel = { draggedKey = null },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        onDrag(amount.y)
                                    }
                                )
                            },
                        colors = if (isDragged || isMoving) {
                            ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        } else {
                            ListItemDefaults.colors()
                        },
                        leadingContent = {
                            Icon(
                                painter = painterResource(R.drawable.ic_drag_indicator),
                                contentDescription = null
                            )
                        },
                        headlineContent = { Text(locale.displayName) },
                        supportingContent = {
                            Text(
                                stringResource(
                                    if (index == 0) {
                                        R.string.language_primary
                                    } else {
                                        R.string.language_secondary
                                    }
                                )
                            )
                        },
                        trailingContent = if (languages.size > 1) {
                            {
                                IconButton(
                                    modifier = Modifier
                                        .focusRequester(removeFocus)
                                        .focusProperties { start = rowFocus },
                                    onClick = {
                                        if (inputModeManager.inputMode == InputMode.Keyboard) {
                                            val next = languages.getOrNull(index + 1)
                                                ?: languages.getOrNull(index - 1)
                                            focusAfterRemove = next?.let(::keyOf)
                                        }
                                        viewModel.remove(locale)
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_cancel),
                                        contentDescription = stringResource(
                                            R.string.language_remove
                                        )
                                    )
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
            }

            item(key = "header-available") {
                SectionHeader(title = stringResource(R.string.language_add))
            }
            if (available.isEmpty()) {
                item(key = "no-results") {
                    Text(
                        modifier = Modifier.padding(dimensionResource(R.dimen.spacing_medium)),
                        text = stringResource(R.string.language_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(items = available, key = { "add-${it.toLanguageTag()}" }) { locale ->
                ListItem(
                    modifier = Modifier.clickable {
                        viewModel.add(locale)
                        searchState.clearText()
                        // With the D-pad, focus follows the language, to move it right away
                        if (inputModeManager.inputMode == InputMode.Touch) {
                            focusManager.clearFocus()
                        } else {
                            focusAfterAdd = keyOf(locale)
                        }
                    },
                    headlineContent = { Text(locale.displayName) },
                    supportingContent = {
                        val native = locale.getDisplayName(locale)
                        if (native != locale.displayName) Text(native)
                    }
                )
            }
        }
    }
}

private const val KEY_PREFIX = "language-"

// The search field and the header come before the languages
private const val FIRST_LANGUAGE_ITEM = 2

private enum class MoveKey { TOGGLE, DROP, UP, DOWN }

/**
 * Moving a language without touch: OK or Enter picks it up and puts it down again, up and down
 * move it while it is picked up, Escape puts it down (Back does too, see BackHandler). While a
 * language is picked up, every arrow key is consumed, so focus stays on it.
 *
 * @return whether the key event was consumed
 */
private fun moveKeys(event: KeyEvent, isMoving: Boolean, onAction: (MoveKey) -> Unit): Boolean {
    val action = when (event.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> MoveKey.TOGGLE
        Key.Escape -> if (isMoving) MoveKey.DROP else return false
        Key.DirectionUp -> if (isMoving) MoveKey.UP else return false
        Key.DirectionDown -> if (isMoving) MoveKey.DOWN else return false
        Key.DirectionLeft, Key.DirectionRight -> return isMoving
        else -> return false
    }
    // Pick up and put down once a press ends, like a click; move on every press and repeat
    val acts = when (action) {
        MoveKey.UP, MoveKey.DOWN -> event.type == KeyEventType.KeyDown
        else -> event.type == KeyEventType.KeyUp
    }
    if (acts) onAction(action)
    return true
}

private fun keyOf(locale: Locale) = KEY_PREFIX + locale.toLanguageTag()
