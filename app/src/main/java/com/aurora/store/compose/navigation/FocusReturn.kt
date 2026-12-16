/*
 * SPDX-FileCopyrightText: 2026 MiMoHo <37556964+MiMoHo@users.noreply.github.com>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.navigation

import android.view.View
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEnterExitScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Keeps D-pad focus where the user expects it, with the same rules on every screen and in every
 * [FocusArea] of a screen, e.g. a details pane beside a list:
 *
 * 1. Start: a screen or area shown for the first time starts on its [FocusRole.Primary] element,
 *    e.g. the main action of app details or the first row of a list, never on the back button.
 *    A screen without one starts in its start area, e.g. the open tab beside the navigation rail
 *    (see [FocusArea]): the rail and the search field never take focus by themselves.
 *    While its content still loads, focus waits invisibly and goes there once it shows, unless a
 *    key was pressed since.
 * 2. Return: back on a screen or in an area, focus is on the element it was left from. When a
 *    sheet, dialog or menu above the screen closes, or an area with focus in it goes away, e.g. a
 *    pane beside app details, that is the element focused before focus went into it. An area
 *    that stands for a choice, e.g. the tabs, returns to the chosen element instead, the
 *    [FocusRole.Selected] one (see [FocusArea]).
 * 3. Removal: when the focused element goes away, e.g. the row of a finished update, focus goes
 *    to the element that follows it in the same column: the one of the same kind that moves into
 *    its place or lies below, else the one above, else the [FocusRole.Primary] element. When a
 *    [FocusRole.Placeholder] goes away, e.g. the button of an empty list, focus goes to the
 *    [FocusRole.Primary] element of the content that replaces it.
 * 4. No detour: the element focus goes to is chosen in the moment focus enters the screen or
 *    area, so it never passes the navigation rail or the back button on the way.
 *
 * Focus enters a screen when it opens, when a dialog or sheet above it closes, and right after
 * the focused element went away: Compose then clears focus, and Android hands it straight back
 * to the window, which moves it into the screen. Every one of these goes through [onEnter] at
 * the screen's root; entering an area goes through [onEnter] at the area's root.
 */
@Stable
class FocusReturn internal constructor(
    internal val lastFocused: MutableMap<Any, Remembered>,
    internal val contentKey: Any
) {
    /** The element that had focus last on a screen or in an area, kept while it is away */
    internal class Remembered(
        val id: Int,
        val bounds: Rect?,
        val role: FocusRole,
        val group: Any?,
        /** Whether it lay in the screen's own window, not in a sheet, dialog or menu above */
        val isInScreenWindow: Boolean,
        /** The key of the [FocusArea] it lay in */
        val areaKey: Any?
    )

    /** A part of the screen with a start and return of its own, see [FocusArea] */
    class Area internal constructor(
        internal val key: Any,
        /** Whether focus returns to where it left the area, or always starts on its primary */
        internal val returnsToLeft: Boolean,
        /** The area this one lies in, if any */
        internal val parent: Area?,
        /** The view of the window the area lies in */
        internal val view: View
    ) {
        /** The area itself and the areas it lies in, innermost first, in its own window */
        internal fun withOuter(): Sequence<Area> =
            generateSequence(this) { it.parent }.filter { it.view === view }

        /** Whether the area is [other] or lies in it */
        internal fun isWithin(other: Area): Boolean = withOuter().any { it === other }

        /** Whether the area starts on a [FocusRole.Primary] element, see [FocusStartsOnPrimary] */
        internal var expectsPrimary = false

        /** Moves focus into the area, which then places it following its rules */
        internal val requester = FocusRequester()

        /** Holds focus within the area, e.g. in a sheet's own window, see [FocusReturn.anchor] */
        internal val anchor = FocusRequester()

        /** Whether the area's anchor may take focus, see [FocusReturn.anchorEnabled] */
        internal var anchorEnabled = false
    }

    /** Whether the screen has just shown again and focus is still to return */
    internal var isPending by mutableStateOf(contentKey in lastFocused)

    /** Whether the screen shows without an element to return focus to */
    internal val isFirstVisit = contentKey !in lastFocused

    /**
     * Handles focus entering [area] other than through the area's root, e.g. when a pane
     * scaffold moves focus into one of its panes: the same as entering the area.
     */
    fun enter(scope: FocusEnterExitScope, area: Area?) = onEnter(scope, usesKeys(), area)

    private var remembered: Remembered?
        get() = lastFocused[contentKey]
        set(value) {
            if (value != null) lastFocused[contentKey] = value
        }

    private fun Area.memoryKey(): Any = AreaKey(contentKey, key)

    private fun rememberedIn(area: Area?): Remembered? =
        if (area == null) remembered else lastFocused[area.memoryKey()]

    /** The element focused last in the screen's own window, below any sheet or dialog */
    private var rememberedInScreenWindow: Remembered?
        get() = lastFocused[WindowKey(contentKey)]
        set(value) {
            if (value != null) lastFocused[WindowKey(contentKey)] = value
        }

    /** The view of the screen's window */
    internal var view: View? = null

    /**
     * Where the screen lies. Elements are placed relative to it: while the screen slides in or
     * out, their places in the window shift, which mixed up which element follows which.
     */
    internal var screenCoordinates: LayoutCoordinates? = null

    /** Whether focus moves by keys, e.g. a D-pad, rather than by touch */
    internal var usesKeys: () -> Boolean = { false }

    /** A marked element on screen, in the screen's window or a sheet or dialog above it */
    internal class Target(
        val id: Int,
        val requester: FocusRequester,
        val view: View,
        val role: FocusRole,
        val group: Any?,
        val area: Area?
    ) {
        var bounds: Rect? = null
        var isFocused = false
        var unfocusedAtNanos = 0L

        fun remember(isInScreenWindow: Boolean) =
            Remembered(id, bounds, role, group, isInScreenWindow, area?.key)
    }

    internal val targets = mutableSetOf<Target>()

    /** The marked element that took focus last */
    internal var current: Target? = null

    /** The focused element that went away, until focus has entered the screen again */
    private var removed: Remembered? = null

    private var removedAtNanos = 0L

    /** Focus entered before the element it belongs on showed: move it there then */
    internal var awaitsTarget by mutableStateOf(false)

    /** Where the element focus waits for lies: the screen, or an area of it */
    private var awaitArea: Area? = null

    /** Counts placed targets, so a screen waiting for one notices when one shows */
    internal var placedTargets by mutableIntStateOf(0)

    /** Whether the screen is on its way out, e.g. sliding away as another one replaces it */
    internal var isLeaving: () -> Boolean = { false }

    /** Whether a key was pressed on the screen since it showed */
    internal var hasKeyInput = false

    /** Counts key presses on the screen, to tell whether one came while focus was waiting */
    internal var keyPresses = 0

    /** [keyPresses] when focus started to wait */
    internal var keyPressesWhenWaiting = 0

    /** Whether the screen starts on a [FocusRole.Primary] element, see [FocusStartsOnPrimary] */
    internal var expectsPrimary = false

    /** Where focus starts on the screen when it has no element of its own to start on */
    internal var startArea: Area? = null

    /** The back button in the screen's top bar, see [screenBackButton] */
    internal val backButton = FocusRequester()

    /** How many back buttons the screen shows, e.g. one in each pane */
    internal var backButtons = 0

    /** Set once the back button turned out to be all there is to focus on the screen */
    internal var isBackButtonAlone = false

    /** Whether an element of the screen has focus */
    internal var hasFocusInside = false

    /** Holds focus, invisibly, while it waits for the element it belongs on */
    internal val anchor = FocusRequester()

    /** Whether the anchor may take focus: only while waiting, never as a first element */
    internal var anchorEnabled = false

    /** Set while focus moves on our own request, so an area entered on the way keeps out */
    private var isMoving = false

    internal fun onFocused(target: Target) {
        // Until focus has returned, e.g. while a reopened sheet gives focus to its first
        // element, keep where it is to return to
        if (!isPending) {
            val last = target.remember(isInScreenWindow = target.view === view)
            remembered = last
            if (last.isInScreenWindow) rememberedInScreenWindow = last
            val from = current
            target.area?.withOuter()?.forEach { area ->
                lastFocused[area.memoryKey()] = last
                // Into the area from outside it: where to return once it goes away (rule 2)
                if (from != null && from.area?.isWithin(area) != true) {
                    lastFocused[EntryKey(contentKey, area.key)] =
                        from.remember(isInScreenWindow = from.view === view)
                }
            }
        }
        current = target
        removed = null
        awaitsTarget = false
    }

    internal fun onRemoved(target: Target) {
        targets -= target
        if (current !== target) return
        current = null
        // A sheet or dialog that closes hands focus back to its own window
        if (target.view !== view) return
        // Removed while focused, or in the same moment as it lost focus: a move to another
        // element would have come with a key press well before
        val justUnfocused = System.nanoTime() - target.unfocusedAtNanos < REMOVAL_WINDOW_NANOS
        if (target.isFocused || justUnfocused) {
            removed = target.remember(isInScreenWindow = true)
            removedAtNanos = System.nanoTime()
        }
    }

    /**
     * The element focus belongs on when it enters the screen, or [area], now, or null if that
     * element does not show yet.
     */
    internal fun enterTarget(area: Area? = null): Target? {
        // An area may lie in a sheet or dialog above the screen, in a window of its own
        val onScreen = targets.filter { it.bounds != null && it.isIn(area) }
        if (area == null) {
            removed?.let { gone -> return cameFrom(gone, onScreen) ?: successorOf(gone, onScreen) }
        }
        if (area != null && !area.returnsToLeft) {
            return onScreen.firstOrNull { it.role == FocusRole.Selected } ?: onScreen.primary()
        }
        val last = rememberedIn(area) ?: return onScreen.primary()
        onScreen.firstOrNull { it.id == last.id }?.let { return it }
        // Back, but not placed yet, e.g. while its pane slides in again: wait for it
        if (isUnplaced(last.id, area)) return null
        // It lay in an area that went away, e.g. a pane that closed: where focus came from
        cameFrom(last, onScreen)?.let { return it }
        // Focus was in a sheet, dialog or menu above the screen, which has closed: back to where
        // it was below it
        val below = rememberedInScreenWindow?.takeIf { area == null && !last.isInScreenWindow }
            ?: return successorOf(last, onScreen)
        return onScreen.firstOrNull { it.id == below.id } ?: successorOf(below, onScreen)
    }

    /** Whether the element with [id] is back on the screen, or in [area], but not placed yet */
    private fun isUnplaced(id: Int, area: Area?): Boolean =
        targets.any { it.id == id && it.bounds == null && it.isIn(area) }

    /** Whether the target lies in [area], or in the screen's own window */
    private fun Target.isIn(area: Area?): Boolean =
        if (area == null) view === this@FocusReturn.view else this.area?.isWithin(area) == true

    /** The element focus waits for, or returns to, if it shows */
    internal fun awaitedTarget(): Target? = enterTarget(if (awaitsTarget) awaitArea else null)

    /**
     * Where focus came from into the area [gone] lay in, if that area went away with it, e.g. a
     * pane that closed: following rule 2, focus returns there, or next to it if that went away
     * too. Null while the area still shows, or if focus started in it.
     */
    private fun cameFrom(gone: Remembered, onScreen: List<Target>): Target? {
        val areaKey = gone.areaKey ?: return null
        if (targets.any { it.area?.key == areaKey }) return null
        val from = lastFocused[EntryKey(contentKey, areaKey)] ?: return null
        return onScreen.firstOrNull { it.id == from.id } ?: successorOf(from, onScreen)
    }

    /** Where focus goes once [gone] went away, following rule 3 */
    private fun successorOf(gone: Remembered, onScreen: List<Target>): Target? {
        val at = gone.bounds
        if (gone.role == FocusRole.Placeholder || at == null) return onScreen.primary()
        val column = onScreen.filter { it.role != FocusRole.Placeholder }
            .filter { it.bounds!!.center.x in at.left..at.right }
            .let { inColumn -> inColumn.filter { it.group == gone.group }.ifEmpty { inColumn } }
        val below = column.filter { it.bounds!!.top >= at.top - 1f }.minByOrNull { it.bounds!!.top }
        val above = column.filter { it.bounds!!.top < at.top }.maxByOrNull { it.bounds!!.top }
        return below ?: above ?: onScreen.primary()
    }

    private fun List<Target>.primary(): Target? = firstOrNull { it.role == FocusRole.Primary }
        ?: firstOrNull { it.role == FocusRole.Placeholder }

    /** Moves focus to [target] on our own request. Returns whether it did. */
    internal fun moveTo(target: Target): Boolean {
        isMoving = true
        try {
            return target.requester.requestFocus()
        } finally {
            isMoving = false
        }
    }

    /**
     * Handles focus entering the screen at its root, or [area] at the area's root: redirects it
     * to [enterTarget]. Until that element shows, focus waits on an invisible anchor at the top
     * of the screen or area: right after the focused element went away, while the screen
     * returns, and on a first visit that starts on a [FocusRole.Primary] element. A key pressed
     * meanwhile moves on from there. A screen without such an element starts in its start area,
     * or below its back button (see [startWithoutPrimary]).
     */
    internal fun onEnter(scope: FocusEnterExitScope, usesKeys: Boolean, area: Area? = null) {
        // On its way to where the screen moves it, focus enters areas too
        if (area != null && isMoving) return
        val target = enterTarget(area)
        val moved = target?.let { moveTo(it) } == true
        if (moved) return
        // Asked into the area or something inside it, e.g. a pane opening there, while its own
        // element can't take focus, e.g. as its pane makes way: the request goes on
        val isAskedIn = scope.requestedFocusDirection == FocusDirection.Enter
        if (target != null && area != null && isAskedIn) return
        if (target != null && !usesKeys) {
            waitForTarget(area)
            scope.cancelFocusChange()
            return
        }
        val awaitsRemembered = target == null &&
            rememberedIn(area)?.let { isUnplaced(it.id, area) } == true
        val waitsForElement = when {
            // The element doesn't take focus yet, e.g. while Android hands focus back to the
            // window once a system dialog above closed, or no longer, e.g. while the pane it
            // lies in makes way for another one. Focus waits for it, and goes elsewhere if asked
            // to meanwhile, e.g. into the new pane.
            target != null -> true
            area == null -> {
                val justRemoved = removed != null &&
                    System.nanoTime() - removedAtNanos < REMOVAL_WINDOW_NANOS
                justRemoved || isPending || (isFirstVisit && expectsPrimary && !hasKeyInput)
            }
            else -> rememberedIn(area) == null && area.expectsPrimary
        }
        val waits = awaitsRemembered || waitsForElement
        if (!usesKeys) return
        if (!waits) {
            if (area == null && target == null) startWithoutPrimary()
            return
        }
        waitForTarget(area)
        // Within the area, which may lie in a window of its own, e.g. a sheet
        if (!holdFocus(area)) scope.cancelFocusChange()
    }

    /**
     * Focus enters the screen, which has no element of its own to start on: into its start area,
     * before focus would go to whatever comes first, e.g. the navigation rail. Without one, it
     * goes to the first element below the back button, which keeps out of focus entering the
     * screen (see [screenBackButton]). Only a screen with nothing else to focus starts on that.
     */
    private fun startWithoutPrimary() {
        if (startArea?.requester?.requestFocus() == true) return
        if (backButtons == 0) return
        view?.post {
            if (hasFocusInside || !usesKeys() || isLeaving()) return@post
            isBackButtonAlone = true
            backButton.requestFocus()
        }
    }

    private fun holdFocus(area: Area?): Boolean {
        if (area == null) {
            anchorEnabled = true
            return anchor.requestFocus().also { anchorEnabled = it }
        }
        area.anchorEnabled = true
        return area.anchor.requestFocus().also { area.anchorEnabled = it }
    }

    private fun waitForTarget(area: Area?) {
        awaitArea = area
        awaitsTarget = true
        keyPressesWhenWaiting = keyPresses
    }
}

/** What a marked element is to its screen, see [FocusReturn] */
enum class FocusRole {
    /** Any element focus may return to */
    Normal,

    /** Where focus starts on the screen, e.g. its main action or the first row of its list */
    Primary,

    /** Shows in place of content that isn't there, e.g. the button of an empty list */
    Placeholder,

    /** The chosen element of a choice, e.g. the open tab, see [FocusArea] */
    Selected
}

val LocalFocusReturn = staticCompositionLocalOf<FocusReturn?> { null }

val LocalFocusArea = staticCompositionLocalOf<FocusReturn.Area?> { null }

/** Provides a [FocusReturn] to each screen of a NavDisplay. */
@Composable
fun <T : Any> rememberFocusReturnNavEntryDecorator(): NavEntryDecorator<T> {
    val lastFocused = remember { mutableMapOf<Any, FocusReturn.Remembered>() }
    return remember {
        NavEntryDecorator(
            onPop = { contentKey ->
                lastFocused.keys.removeAll { key ->
                    val screen = when (key) {
                        is AreaKey -> key.screen
                        is WindowKey -> key.screen
                        is EntryKey -> key.screen
                        else -> key
                    }
                    screen == contentKey
                }
            }
        ) { entry ->
            val focusReturn = remember(entry.contentKey) {
                FocusReturn(lastFocused, entry.contentKey)
            }
            // Leaving: the screen another one replaces keeps its elements until it slid out
            val transition = LocalNavAnimatedContentScope.current.transition
            focusReturn.isLeaving = { transition.targetState != EnterExitState.Visible }
            FocusAreaBox(focusReturn, Modifier) { entry.Content() }
        }
    }
}

/**
 * A part of a screen with a start and return of its own (see [FocusReturn]), e.g. a pane beside
 * a list: focus entering it starts on its [FocusRole.Primary] element, or returns to where it
 * left the area. [key] tells apart what it shows, e.g. the app of a details pane. An area that
 * stands for a choice, e.g. tabs, passes [returnsToLeft] false: focus entering it always goes to
 * the chosen element, marked as [FocusRole.Selected]. The area marked [startsScreen], e.g. the
 * open tab beside a navigation rail, is where focus starts on a screen that has no
 * [FocusRole.Primary] element of its own. Outside a screen with a [FocusReturn] the area keeps
 * its rules to itself.
 */
@Composable
fun FocusArea(
    key: Any,
    modifier: Modifier = Modifier,
    returnsToLeft: Boolean = true,
    startsScreen: Boolean = false,
    content: @Composable () -> Unit
) {
    val screen = LocalFocusReturn.current
    if (screen == null) {
        val lastFocused = remember { mutableMapOf<Any, FocusReturn.Remembered>() }
        val focusReturn = remember(key) { FocusReturn(lastFocused, key) }
        CompositionLocalProvider(LocalFocusArea provides null) {
            FocusAreaBox(focusReturn, modifier, content)
        }
        return
    }
    val parent = LocalFocusArea.current
    val view = LocalView.current
    val area = remember(key, returnsToLeft, parent, view) {
        FocusReturn.Area(key, returnsToLeft, parent, view)
    }
    if (startsScreen) {
        DisposableEffect(area) {
            screen.startArea = area
            onDispose { if (screen.startArea === area) screen.startArea = null }
        }
    }
    // In a window of its own, e.g. a sheet, focus enters the area once that window has focus,
    // which on its own gave focus to no element or to its first one
    var hasFocusInside by remember { mutableStateOf(false) }
    val isInOwnWindow = view !== screen.view
    val windowInfo = LocalWindowInfo.current
    if (isInOwnWindow) {
        LaunchedEffect(area) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
            repeat(FOCUS_ATTEMPTS) {
                withFrameNanos { }
                if (!screen.usesKeys() || hasFocusInside || area.requester.requestFocus()) {
                    return@LaunchedEffect
                }
            }
        }
    }
    CompositionLocalProvider(LocalFocusArea provides area) {
        Box(
            modifier = modifier
                .focusRequester(area.requester)
                .onFocusChanged { hasFocusInside = it.hasFocus }
                .focusProperties {
                    onEnter = { if (!screen.isLeaving()) screen.enter(this, area) }
                }
                .focusGroup(),
            propagateMinConstraints = true
        ) {
            content()
            FocusAnchor(
                requester = area.anchor,
                isEnabled = { area.anchorEnabled },
                onLeft = { area.anchorEnabled = false }
            )
        }
    }
}

/** Where an area of a screen keeps the element it had focus on last, see [FocusArea] */
private data class AreaKey(val screen: Any, val area: Any)

/** Where a screen keeps the element it had focus on last in its own window */
private data class WindowKey(val screen: Any)

/** Where a screen keeps the element focus came from into an area of it, see [FocusReturn] */
private data class EntryKey(val screen: Any, val area: Any)

@Composable
private fun FocusAreaBox(
    focusReturn: FocusReturn,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    val inputModeManager = LocalInputModeManager.current
    val usesKeys = { inputModeManager.inputMode == InputMode.Keyboard }
    focusReturn.view = LocalView.current
    focusReturn.usesKeys = usesKeys

    // Back on the screen, or focus waiting for the element it belongs on: move focus there once
    // that element shows, which takes a few frames while the screen slides in and its lists lay
    // out, or longer while its content loads
    LaunchedEffect(focusReturn) {
        snapshotFlow {
            Triple(focusReturn.isPending, focusReturn.awaitsTarget, focusReturn.placedTargets)
        }.collect { (isPending, awaitsTarget) ->
            if (!isPending && !awaitsTarget) return@collect
            repeat(FOCUS_ATTEMPTS) {
                withFrameNanos { }
                val keyPressedSince = if (awaitsTarget) {
                    focusReturn.keyPresses > focusReturn.keyPressesWhenWaiting
                } else {
                    focusReturn.hasKeyInput
                }
                if (!usesKeys() || focusReturn.isLeaving() || keyPressedSince) {
                    focusReturn.isPending = false
                    focusReturn.awaitsTarget = false
                    return@collect
                }
                val target = focusReturn.awaitedTarget() ?: return@collect
                if (focusReturn.moveTo(target)) {
                    focusReturn.isPending = false
                    focusReturn.awaitsTarget = false
                    return@collect
                }
            }
        }
    }
    // Only while the screen comes in: an element showing up later, e.g. when scrolled into view,
    // must not pull focus away from where the user went since
    LaunchedEffect(focusReturn, focusReturn.isPending) {
        if (!focusReturn.isPending) return@LaunchedEffect
        delay(RETURN_WINDOW_MILLIS)
        focusReturn.isPending = false
    }

    CompositionLocalProvider(LocalFocusReturn provides focusReturn) {
        Box(
            modifier = modifier
                .onGloballyPositioned { focusReturn.screenCoordinates = it }
                .onFocusChanged { focusReturn.hasFocusInside = it.hasFocus }
                .onPreviewKeyEvent {
                    focusReturn.hasKeyInput = true
                    focusReturn.keyPresses++
                    false
                }
                .focusProperties {
                    onEnter = {
                        if (!focusReturn.isLeaving()) focusReturn.onEnter(this, usesKeys())
                    }
                }
                .focusGroup(),
            propagateMinConstraints = true
        ) {
            content()
            FocusAnchor(
                requester = focusReturn.anchor,
                isEnabled = { focusReturn.anchorEnabled },
                onLeft = { focusReturn.anchorEnabled = false }
            )
        }
    }
}

/** Holds focus, invisibly, while it waits for the element it belongs on, see [FocusReturn] */
@Composable
private fun FocusAnchor(requester: FocusRequester, isEnabled: () -> Boolean, onLeft: () -> Unit) {
    Box(
        modifier = Modifier
            .size(1.dp)
            .focusProperties { canFocus = isEnabled() }
            .focusRequester(requester)
            .onFocusChanged { if (!it.isFocused) onLeft() }
            .focusable()
    )
}

/**
 * Lets this element take focus again when the user returns to its screen and it had focus last,
 * and makes it a place for focus to go when the focused element above it goes away (see
 * [FocusReturn]). Put it before the element's clickable or focusable. Elements composed in a loop
 * without keys share a position, pass a [key] to tell them apart. Elements of the same kind, e.g.
 * the update buttons of a list, share a [group]: focus moves from one to the next.
 */
@Composable
fun Modifier.focusReturnTarget(
    key: Any? = null,
    role: FocusRole = FocusRole.Normal,
    group: Any? = null
): Modifier {
    val focusReturn = LocalFocusReturn.current ?: return this
    val area = LocalFocusArea.current
    val id = 31 * currentCompositeKeyHash + key.hashCode()
    val requester = remember { FocusRequester() }
    val view = LocalView.current
    val target = remember(focusReturn, role, group, area) {
        FocusReturn.Target(id, requester, view, role, group, area)
    }
    DisposableEffect(target) {
        focusReturn.targets += target
        onDispose { focusReturn.onRemoved(target) }
    }
    return this
        .focusRequester(requester)
        .onGloballyPositioned {
            val isFirstPlacement = target.bounds == null
            val screen = focusReturn.screenCoordinates
                ?.takeIf { screen -> screen.isAttached && view === focusReturn.view }
            target.bounds = screen?.localBoundingBoxOf(it, clipBounds = false)
                ?: it.boundsInWindow()
            if (isFirstPlacement) focusReturn.placedTargets++
        }
        .onFocusChanged {
            if (it.isFocused) {
                focusReturn.onFocused(target)
            } else if (target.isFocused) {
                target.unfocusedAtNanos = System.nanoTime()
            }
            target.isFocused = it.isFocused
        }
}

/**
 * Declares that the screen starts on its [FocusRole.Primary] element, e.g. the main action of app
 * details, which shows only once its content has loaded. Until then focus waits invisibly
 * instead of starting on the back button.
 */
@Composable
fun FocusStartsOnPrimary() {
    val area = LocalFocusArea.current
    if (area != null) {
        area.expectsPrimary = true
    } else {
        LocalFocusReturn.current?.expectsPrimary = true
    }
}

/**
 * Marks the back button in a screen's top bar. Focus starts below it, on the screen's
 * [FocusRole.Primary] element, or without one on the first element below it (see [FocusReturn]).
 */
@Composable
fun Modifier.screenBackButton(): Modifier {
    val focusReturn = LocalFocusReturn.current ?: return this
    DisposableEffect(focusReturn) {
        focusReturn.backButtons++
        onDispose { focusReturn.backButtons-- }
    }
    return this
        .focusRequester(focusReturn.backButton)
        // Out of reach for focus entering the screen, e.g. as the screen opens: Compose would
        // pick the back button, the first element at the top, before the screen could move focus
        // to its first element below it
        .focusProperties {
            canFocus = focusReturn.hasFocusInside || focusReturn.isBackButtonAlone
        }
}

private const val RETURN_WINDOW_MILLIS = 1500L
private const val FOCUS_ATTEMPTS = 10
private const val REMOVAL_WINDOW_NANOS = 100_000_000L
