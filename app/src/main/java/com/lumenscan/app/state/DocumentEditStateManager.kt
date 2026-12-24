package com.lumenscan.app.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lumenscan.app.model.ScanPage

/**
 * Immutable point-in-time snapshot of an active document editing session.
 * Because every crop, rotation, filter, straighten, signature, or redaction
 * writes an immutable processed JPEG path (while keeping original sourcePath),
 * pushing/popping snapshots restores both crop geometry and rendered bitmaps in O(1).
 */
data class DocumentEditSnapshot(
    val pages: List<ScanPage>,
    val activePageIndex: Int,
    val actionLabel: String
)

/**
 * Centralized stack-based state manager for all document cropping and transformation operations
 * across both CropMeshCanvas and FilterStudioScreen.
 *
 * Supports:
 * - Atomic transformations via [commitTransformation] (Rotate, Filter, Straighten, Delete, Reorder, Split, Sign, Redact, AI Scan, Flatten)
 * - Continuous interactive gestures via [recordCheckpoint] + [updateLivePages] (60 FPS corner/edge mesh dragging without flooding the stack)
 * - Bounded undo/redo stacks ([maxHistory] entries) with descriptive action labels for user feedback
 */
@Stable
class DocumentEditStateManager(
    private val maxHistory: Int = 40,
    //eng Optional callback invoked with processed JPEG paths that are no longer referenced by current pages or undo/redo stacks.
    private val onEvictPaths: ((Set<String>) -> Unit)? = null
) {
    var pages by mutableStateOf<List<ScanPage>>(emptyList())
        private set

    var activePageIndex by mutableIntStateOf(0)
        private set

    private val undoStack = mutableStateListOf<DocumentEditSnapshot>()
    private val redoStack = mutableStateListOf<DocumentEditSnapshot>()

    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    val undoDepth: Int
        get() = undoStack.size

    val redoDepth: Int
        get() = redoStack.size

    val nextUndoLabel: String?
        get() = undoStack.lastOrNull()?.actionLabel

    val nextRedoLabel: String?
        get() = redoStack.lastOrNull()?.actionLabel

    /**
     * Starts or switches to a fresh document editing session, clearing any prior document's history.
     */
    //eng Resets editing session and notifies listener about any orphaned undo/redo processed files.
    fun resetSession(initialPages: List<ScanPage>, initialIndex: Int = 0) {
        val candidateEvictions = collectProcessedPaths(undoStack) + collectProcessedPaths(redoStack)
        pages = initialPages
        activePageIndex = clampIndex(initialIndex, initialPages.size)
        undoStack.clear()
        redoStack.clear()
        emitEvictions(candidateEvictions)
    }

    /**
     * Records a checkpoint of the current state before a continuous gesture (e.g. crop handle drag)
     * or an async transformation starts. Clears the redo stack per standard undo/redo stack semantics.
     */
    fun recordCheckpoint(actionLabel: String) {
        if (pages.isEmpty()) return
        val top = undoStack.lastOrNull()
        if (top != null && top.pages == pages && top.activePageIndex == activePageIndex) {
            // Update label only if identical snapshot is already on top
            undoStack[undoStack.lastIndex] = top.copy(actionLabel = actionLabel)
        } else {
            pushUndo(
                DocumentEditSnapshot(
                    pages = pages,
                    activePageIndex = activePageIndex,
                    actionLabel = actionLabel
                )
            )
        }
        clearRedoAndEvict()
    }

    /**
     * Updates the current pages in-place without pushing a new undo frame.
     * Pair with [recordCheckpoint] on drag start for fluid 60 FPS mesh manipulation.
     */
    fun updateLivePages(nextPages: List<ScanPage>, nextActiveIndex: Int = activePageIndex) {
        pages = nextPages
        activePageIndex = clampIndex(nextActiveIndex, nextPages.size)
    }

    /**
     * Atomically records the pre-edit state on the undo stack and commits the transformed state.
     * Skips pushing a frame if the transformation produced no state change.
     */
    fun commitTransformation(
        actionLabel: String,
        nextPages: List<ScanPage>,
        nextActiveIndex: Int = activePageIndex
    ) {
        val clampedNext = clampIndex(nextActiveIndex, nextPages.size)
        if (nextPages == pages && clampedNext == activePageIndex) return

        if (pages.isNotEmpty()) {
            pushUndo(
                DocumentEditSnapshot(
                    pages = pages,
                    activePageIndex = activePageIndex,
                    actionLabel = actionLabel
                )
            )
        }
        pages = nextPages
        activePageIndex = clampedNext
        clearRedoAndEvict()
    }

    /**
     * Changes the currently viewed page index without altering undo/redo history.
     */
    fun selectPage(index: Int) {
        activePageIndex = clampIndex(index, pages.size)
    }

    /**
     * Pops the most recent snapshot from the undo stack, pushes the current state onto the redo stack,
     * and returns the label of the undone operation (or null if the stack is empty).
     */
    fun undo(): String? {
        if (undoStack.isEmpty()) return null
        val prev = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(
            DocumentEditSnapshot(
                pages = pages,
                activePageIndex = activePageIndex,
                actionLabel = prev.actionLabel
            )
        )
        var evicted: Set<String> = emptySet()
        if (redoStack.size > maxHistory) {
            evicted = extractProcessedPaths(redoStack.removeAt(0).pages)
        }
        pages = prev.pages
        activePageIndex = clampIndex(prev.activePageIndex, prev.pages.size)
        emitEvictions(evicted)
        return prev.actionLabel
    }

    /**
     * Pops the most recent snapshot from the redo stack, pushes the current state onto the undo stack,
     * and returns the label of the redone operation (or null if the redo stack is empty).
     */
    fun redo(): String? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeAt(redoStack.lastIndex)
        pushUndo(
            DocumentEditSnapshot(
                pages = pages,
                activePageIndex = activePageIndex,
                actionLabel = next.actionLabel
            )
        )
        pages = next.pages
        activePageIndex = clampIndex(next.activePageIndex, next.pages.size)
        return next.actionLabel
    }

    private fun pushUndo(snapshot: DocumentEditSnapshot) {
        undoStack.add(snapshot)
        if (undoStack.size > maxHistory) {
            val evicted = extractProcessedPaths(undoStack.removeAt(0).pages)
            emitEvictions(evicted)
        }
    }

    //eng Clears the redo stack and reports any processed paths no longer referenced anywhere in this manager.
    private fun clearRedoAndEvict() {
        if (redoStack.isEmpty()) return
        val candidates = collectProcessedPaths(redoStack)
        redoStack.clear()
        emitEvictions(candidates)
    }

    //eng Filters candidate paths against currently active pages and both stacks before firing the cleanup callback.
    private fun emitEvictions(candidates: Set<String>) {
        val callback = onEvictPaths ?: return
        if (candidates.isEmpty()) return
        val retained = extractProcessedPaths(pages) +
            collectProcessedPaths(undoStack) +
            collectProcessedPaths(redoStack)
        val trulyOrphaned = candidates - retained
        if (trulyOrphaned.isNotEmpty()) {
            callback(trulyOrphaned)
        }
    }

    private fun collectProcessedPaths(stack: List<DocumentEditSnapshot>): Set<String> {
        if (stack.isEmpty()) return emptySet()
        val result = HashSet<String>()
        stack.forEach { snap ->
            snap.pages.forEach { page ->
                if (page.processedPath.isNotBlank()) result.add(page.processedPath)
            }
        }
        return result
    }

    private fun extractProcessedPaths(list: List<ScanPage>): Set<String> {
        if (list.isEmpty()) return emptySet()
        val result = HashSet<String>()
        list.forEach { page ->
            if (page.processedPath.isNotBlank()) result.add(page.processedPath)
        }
        return result
    }

    private fun clampIndex(index: Int, size: Int): Int =
        if (size <= 0) 0 else index.coerceIn(0, size - 1)
}

@Composable
fun rememberDocumentEditStateManager(
    maxHistory: Int = 40,
    onEvictPaths: ((Set<String>) -> Unit)? = null
): DocumentEditStateManager =
    remember(maxHistory, onEvictPaths) {
        DocumentEditStateManager(maxHistory = maxHistory, onEvictPaths = onEvictPaths)
    }
