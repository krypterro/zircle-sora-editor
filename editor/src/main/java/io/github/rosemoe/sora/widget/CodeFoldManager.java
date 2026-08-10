/*
 *    sora-editor - the awesome code editor for Android
 *    https://github.com/Rosemoe/sora-editor
 *    Copyright (C) 2020-2024  Rosemoe
 *
 *     This library is free software; you can redistribute it and/or
 *     modify it under the terms of the GNU Lesser General Public
 *     License as published by the Free Software Foundation; either
 *     version 2.1 of the License, or (at your option) any later version.
 *
 *     This library is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *     Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public
 *     License along with this library; if not, write to the Free Software
 *     Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301
 *     USA
 *
 *     Please contact Rosemoe by email 2073412493@qq.com if you need
 *     additional information or have any questions
 */
package io.github.rosemoe.sora.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import io.github.rosemoe.sora.lang.styling.CodeBlock;

/**
 * Manages code folding state for a {@link CodeEditor}.
 * <p>
 * The foldable regions are derived from the {@link CodeBlock} list produced by the active
 * language analyzer (indent-based blocks for Monarch/TextMate, brace-based blocks for
 * languages that provide them). A fold hides every line strictly between the region start
 * line and its end line, keeping the start line visible and replaced by a fold placeholder.
 * <p>
 * All line/row mapping helpers used by the layouts live here so that both
 * {@link io.github.rosemoe.sora.widget.layout.LineBreakLayout} and
 * {@link io.github.rosemoe.sora.widget.layout.WordwrapLayout} share the same math.
 *
 * @author Deckard (Zino MX)
 */
public final class CodeFoldManager {

    /**
     * A single active fold. {@code startLine} stays visible; lines
     * {@code (startLine, endLine]} are hidden.
     */
    public static final class FoldRange {
        public final int startLine;
        public final int endLine;

        FoldRange(int startLine, int endLine) {
            this.startLine = startLine;
            this.endLine = endLine;
        }
    }

    /**
     * Notified when the set of active folds changes (fold/unfold/foldAll/unfoldAll).
     */
    public interface OnFoldStateChangeListener {
        void onFoldStateChanged(@NonNull CodeFoldManager manager);
    }

    private final CodeEditor editor;

    /**
     * Foldable regions, sorted by start line, disjoint (derived from analyzer blocks).
     */
    private final List<CodeBlock> regions = new ArrayList<>();

    /**
     * Active folds, sorted by start line, disjoint.
     */
    private final List<FoldRange> folds = new ArrayList<>();

    /**
     * Whether code folding is enabled for the editor.
     */
    private boolean enabled = false;

    @Nullable
    private OnFoldStateChangeListener listener;

    public CodeFoldManager(@NonNull CodeEditor editor) {
        this.editor = editor;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }
        this.enabled = enabled;
        if (!enabled) {
            folds.clear();
            notifyChanged();
        } else {
            // Refresh regions from the latest styles so markers appear immediately
            var styles = editor == null ? null : editor.getStyles();
            setRegions(styles == null ? null : styles.blocks);
        }
        if (editor != null) {
            editor.notifyFoldStateChanged();
        }
    }

    /**
     * Called when new analyze results arrive. Preserves folds that still map to a region.
     * <p>
     * The block list produced by {@link io.github.rosemoe.sora.langs.textmate.TextMateAnalyzer}
     * is sorted by end line (see {@code CodeBlock.COMPARATOR_END}); the manager needs
     * start-line order for {@link #getRegionAt(int)} / {@link #getFoldAt(int)} to work.
     */
    public void setRegions(@Nullable List<CodeBlock> blocks) {
        regions.clear();
        if (blocks != null) {
            for (var block : blocks) {
                if (block != null && block.endLine > block.startLine) {
                    regions.add(block);
                }
            }
        }
        regions.sort(CodeBlock.COMPARATOR_START);
        // Drop folds whose start line no longer starts a region
        boolean dropped = false;
        for (int i = folds.size() - 1; i >= 0; i--) {
            if (!isRegionStart(folds.get(i).startLine)) {
                folds.remove(i);
                dropped = true;
            }
        }
        if (dropped && editor != null) {
            editor.notifyFoldStateChanged();
        }
    }

    public boolean isEnabledForRegions() {
        return enabled && !regions.isEmpty();
    }

    /**
     * @return the list of active folds (read-only access; do not mutate)
     */
    @NonNull
    public List<FoldRange> getFolds() {
        return folds;
    }

    /**
     * @return the foldable region starting at the given line, or null.
     */
    @Nullable
    public CodeBlock getRegionAt(int line) {
        for (var region : regions) {
            if (region.startLine > line) {
                break;
            }
            if (region.startLine == line) {
                return region;
            }
        }
        return null;
    }

    public boolean isRegionStart(int line) {
        return getRegionAt(line) != null;
    }

    /**
     * @return the active fold starting at the given line, or null.
     */
    @Nullable
    public FoldRange getFoldAt(int line) {
        for (var fold : folds) {
            if (fold.startLine > line) {
                break;
            }
            if (fold.startLine == line) {
                return fold;
            }
        }
        return null;
    }

    /**
     * @return whether the given line is hidden by an active fold.
     */
    public boolean isLineHidden(int line) {
        for (var fold : folds) {
            if (fold.endLine < line) {
                continue;
            }
            if (fold.startLine < line && line <= fold.endLine) {
                return true;
            }
            if (fold.startLine >= line) {
                return false;
            }
        }
        return false;
    }

    /**
     * @return the number of lines hidden by active folds (used for row count math).
     */
    public int getHiddenLineCount() {
        int count = 0;
        for (var fold : folds) {
            count += fold.endLine - fold.startLine;
        }
        return count;
    }

    /**
     * Maps a real line to its visible row index in a 1-row-per-line layout.
     * Hidden lines map to the visible row of their fold start line.
     */
    public int getVisibleRow(int line) {
        int hidden = 0;
        for (var fold : folds) {
            if (line <= fold.startLine) {
                break;
            }
            if (line <= fold.endLine) {
                // Inside this fold: map to the fold start's visible row
                return fold.startLine - hidden;
            }
            hidden += fold.endLine - fold.startLine;
        }
        return line - hidden;
    }

    /**
     * Maps a visible row index to its real line in a 1-row-per-line layout.
     */
    public int getRealLine(int row) {
        int hidden = 0;
        for (var fold : folds) {
            int startVisible = fold.startLine - hidden;
            if (row < startVisible) {
                break;
            }
            if (row == startVisible) {
                return fold.startLine;
            }
            hidden += fold.endLine - fold.startLine;
        }
        return row + hidden;
    }

    /**
     * Toggles the fold for the region starting at the given line.
     *
     * @return true if the fold state changed
     */
    public boolean toggleFold(int line) {
        if (!enabled) {
            return false;
        }
        if (getFoldAt(line) != null) {
            return unfold(line);
        }
        var region = getRegionAt(line);
        if (region == null) {
            return false;
        }
        int endLine = Math.min(region.endLine, getLastDocumentLine());
        if (line >= endLine) {
            return false;
        }
        // Remove any existing folds fully inside the new fold to keep the list disjoint
        for (int i = folds.size() - 1; i >= 0; i--) {
            var fold = folds.get(i);
            if (fold.startLine > region.startLine && fold.endLine < endLine) {
                folds.remove(i);
            }
        }
        folds.add(new FoldRange(region.startLine, endLine));
        folds.sort((a, b) -> Integer.compare(a.startLine, b.startLine));
        notifyChanged();
        return true;
    }

    public boolean unfold(int line) {
        for (int i = 0; i < folds.size(); i++) {
            if (folds.get(i).startLine == line) {
                folds.remove(i);
                notifyChanged();
                return true;
            }
        }
        return false;
    }

    public void unfoldAll() {
        if (folds.isEmpty()) {
            return;
        }
        folds.clear();
        notifyChanged();
    }

    /**
     * Folds every top-level (outermost) region. Nested regions are skipped so that
     * the fold list stays disjoint and the row math in {@link #getVisibleRow(int)} /
     * {@link #getRealLine(int)} remains exact.
     */
    public void foldAll() {
        if (!enabled) {
            return;
        }
        folds.clear();
        int lastEnd = -1;
        int lastDocumentLine = getLastDocumentLine();
        for (var region : regions) {
            if (region.startLine > lastDocumentLine) {
                break;
            }
            int endLine = Math.min(region.endLine, lastDocumentLine);
            if (region.startLine >= endLine || region.startLine <= lastEnd) {
                // This region is outside the current document, too short to fold, or
                // nested inside the fold we just added. Folding it too would either
                // create invalid layout rows or double-count hidden lines.
                continue;
            }
            folds.add(new FoldRange(region.startLine, endLine));
            lastEnd = endLine;
        }
        if (!folds.isEmpty()) {
            notifyChanged();
        }
    }

    /**
     * @return the fold that hides the given line, or null.
     */
    @Nullable
    public FoldRange getFoldContaining(int line) {
        for (var fold : folds) {
            if (fold.endLine < line) {
                continue;
            }
            if (fold.startLine < line && line <= fold.endLine) {
                return fold;
            }
            if (fold.startLine >= line) {
                return null;
            }
        }
        return null;
    }

    /**
     * Called when the text content changes. Folds intersecting the edit are dropped;
     * folds after the edit are shifted by the line delta. Same-line edits on the fold
     * start line (typing at the caret) do not change the block structure, so those
     * folds are preserved.
     */
    public void onContentChanged(int startLine, int endLine, int lineDelta) {
        if (folds.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (int i = folds.size() - 1; i >= 0; i--) {
            var fold = folds.get(i);
            if (fold.startLine > endLine) {
                // Whole fold moved by the delta; recreate entry with shifted lines
                int newStart = fold.startLine + lineDelta;
                int newEnd = fold.endLine + lineDelta;
                if (newStart < newEnd) {
                    folds.set(i, new FoldRange(newStart, newEnd));
                    changed = true;
                } else {
                    folds.remove(i);
                    changed = true;
                }
            } else if (fold.startLine == startLine && endLine > startLine) {
                // Multi-line edit starting exactly at the fold start: structure
                // changed, drop the fold.
                folds.remove(i);
                changed = true;
            } else if (fold.startLine > startLine && fold.startLine <= endLine) {
                // Fold starts inside the edited range: drop it
                folds.remove(i);
                changed = true;
            } else if (fold.endLine >= startLine) {
                // Fold started before the edit but its end is inside/after it.
                // A same-line edit on the fold start line does not change the
                // structure, so keep the fold in that case.
                if (!(startLine == endLine && startLine == fold.startLine)) {
                    folds.remove(i);
                    changed = true;
                }
            }
        }
        if (changed) {
            folds.sort((a, b) -> Integer.compare(a.startLine, b.startLine));
            notifyChanged();
        }
    }

    @Nullable
    public OnFoldStateChangeListener getListener() {
        return listener;
    }

    public void setListener(@Nullable OnFoldStateChangeListener listener) {
        this.listener = listener;
    }

    private int getLastDocumentLine() {
        return editor == null ? Integer.MAX_VALUE : Math.max(0, editor.getText().getLineCount() - 1);
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onFoldStateChanged(this);
        }
    }
}
