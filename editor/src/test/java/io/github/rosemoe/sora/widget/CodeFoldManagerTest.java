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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import io.github.rosemoe.sora.lang.styling.CodeBlock;

/**
 * Unit tests for the pure line/row mapping math of {@link CodeFoldManager}.
 * The manager is constructed with a {@code null} editor because none of the
 * methods under test touch the editor instance.
 */
public class CodeFoldManagerTest {

    private CodeFoldManager manager;

    @Before
    public void setUp() {
        manager = new CodeFoldManager(null);
        manager.setEnabled(true);
    }

    private void setRegions(int... startEnd) {
        List<CodeBlock> blocks = new ArrayList<>();
        for (int i = 0; i < startEnd.length; i += 2) {
            CodeBlock block = new CodeBlock();
            block.startLine = startEnd[i];
            block.endLine = startEnd[i + 1];
            blocks.add(block);
        }
        manager.setRegions(blocks);
    }

    @Test
    public void singleFoldVisibleRowMapping() {
        setRegions(2, 5);
        manager.toggleFold(2);
        // Folds hide lines (2, 5] -> 3 hidden lines
        assertEquals(3, manager.getHiddenLineCount());
        // Real line -> visible row
        assertEquals(0, manager.getVisibleRow(0));
        assertEquals(1, manager.getVisibleRow(1));
        assertEquals(2, manager.getVisibleRow(2)); // fold start stays visible
        assertEquals(2, manager.getVisibleRow(3)); // hidden line maps to fold start row
        assertEquals(2, manager.getVisibleRow(5));
        assertEquals(3, manager.getVisibleRow(6)); // line after fold
        assertEquals(4, manager.getVisibleRow(7));
        // Visible row -> real line
        assertEquals(0, manager.getRealLine(0));
        assertEquals(1, manager.getRealLine(1));
        assertEquals(2, manager.getRealLine(2));
        assertEquals(6, manager.getRealLine(3));
        assertEquals(7, manager.getRealLine(4));
        // Hidden checks
        assertFalse(manager.isLineHidden(2));
        assertTrue(manager.isLineHidden(3));
        assertTrue(manager.isLineHidden(5));
        assertFalse(manager.isLineHidden(6));
        assertNotNull(manager.getFoldContaining(4));
        assertEquals(2, manager.getFoldContaining(4).startLine);
    }

    @Test
    public void twoFoldsVisibleRowMapping() {
        setRegions(2, 5, 10, 12);
        manager.toggleFold(2);
        manager.toggleFold(10);
        assertEquals(5, manager.getHiddenLineCount());
        // Rows: 0,1,2(fold start),3(line6),4(line7),5(line8),6(line9),7(line10 start),8(line13)
        assertEquals(3, manager.getVisibleRow(6));
        assertEquals(7, manager.getVisibleRow(10));
        assertEquals(7, manager.getVisibleRow(12));
        assertEquals(8, manager.getVisibleRow(13));
        assertEquals(10, manager.getRealLine(7));
        assertEquals(13, manager.getRealLine(8));
    }

    @Test
    public void toggleFoldToggles() {
        setRegions(2, 5);
        assertTrue(manager.toggleFold(2));
        assertNotNull(manager.getFoldAt(2));
        assertTrue(manager.toggleFold(2));
        assertNull(manager.getFoldAt(2));
        assertEquals(0, manager.getHiddenLineCount());
    }

    @Test
    public void toggleFoldOnNonRegionDoesNothing() {
        setRegions(2, 5);
        assertFalse(manager.toggleFold(10));
        assertEquals(0, manager.getHiddenLineCount());
    }

    @Test
    public void foldAllAndUnfoldAll() {
        setRegions(2, 5, 10, 12);
        manager.foldAll();
        assertEquals(5, manager.getHiddenLineCount());
        manager.unfoldAll();
        assertEquals(0, manager.getHiddenLineCount());
    }

    @Test
    public void regionsSortedByStartSupportOuterFold() {
        // TextMateAnalyzer emits blocks sorted by endLine; the manager must re-sort
        // by startLine so the outer block at line 0 is recognized as a region start.
        List<CodeBlock> blocks = new ArrayList<>();
        CodeBlock inner = new CodeBlock();
        inner.startLine = 1;
        inner.endLine = 2;
        CodeBlock outer = new CodeBlock();
        outer.startLine = 0;
        outer.endLine = 3;
        blocks.add(inner); // end-sorted order: inner before outer
        blocks.add(outer);
        manager.setRegions(blocks);

        assertTrue(manager.isRegionStart(0));
        assertTrue(manager.isRegionStart(1));
        assertFalse(manager.isRegionStart(3));

        assertTrue(manager.toggleFold(0));
        assertEquals(3, manager.getHiddenLineCount());
        assertEquals(1, manager.getVisibleRow(4)); // line 4 is the first row after the fold
        assertEquals(4, manager.getRealLine(1));
    }

    @Test
    public void foldAllSkipsNestedRegions() {
        setRegions(2, 5, 3, 4); // nested: 3-4 inside 2-5
        manager.foldAll();
        // Only the outermost region folds; hidden = 3, not 3 + 1 (double count)
        assertEquals(3, manager.getHiddenLineCount());
        assertEquals(1, manager.getFolds().size());
    }

    @Test
    public void toggleNestedRegionInsideOuter() {
        setRegions(2, 5, 3, 4);
        // Folding the inner block hides exactly one line
        assertTrue(manager.toggleFold(3));
        assertEquals(1, manager.getHiddenLineCount());
        // Folding the outer block replaces the inner fold (kept disjoint)
        assertTrue(manager.toggleFold(2));
        assertEquals(3, manager.getHiddenLineCount());
        assertNull(manager.getFoldAt(3));
        assertNotNull(manager.getFoldAt(2));
    }

    @Test
    public void foldingOuterRemovesInnerFolds() {
        setRegions(2, 5, 3, 4);
        manager.toggleFold(3); // inner fold
        assertEquals(1, manager.getHiddenLineCount());
        manager.toggleFold(2); // outer fold hides the inner one
        assertEquals(3, manager.getHiddenLineCount());
        // Inner fold must be gone, otherwise lines would double count
        assertNull(manager.getFoldAt(3));
    }

    @Test
    public void contentChangeDropsIntersectingFold() {
        setRegions(2, 5);
        manager.toggleFold(2);
        manager.onContentChanged(3, 3, 0); // edit inside the folded block
        assertNull(manager.getFoldAt(2));
        assertEquals(0, manager.getHiddenLineCount());
    }

    @Test
    public void contentChangeKeepsFoldOnSameLineStartEdit() {
        setRegions(2, 5);
        manager.toggleFold(2);
        // Typing on the fold start line itself must not drop the fold
        manager.onContentChanged(2, 2, 0);
        assertNotNull(manager.getFoldAt(2));
        assertEquals(3, manager.getHiddenLineCount());
    }

    @Test
    public void contentChangeDropsFoldOnMultiLineEditAtStart() {
        setRegions(2, 5);
        manager.toggleFold(2);
        // Multi-line insert starting at the fold start changes the structure
        manager.onContentChanged(2, 4, 2);
        assertNull(manager.getFoldAt(2));
        assertEquals(0, manager.getHiddenLineCount());
    }

    @Test
    public void contentChangeShiftsFoldsAfterInsert() {
        setRegions(2, 5, 10, 12);
        manager.toggleFold(10);
        assertEquals(2, manager.getHiddenLineCount());
        // Insert 3 lines before line 10
        manager.onContentChanged(7, 9, 2);
        assertNull(manager.getFoldAt(10));
        assertNotNull(manager.getFoldAt(12));
        assertEquals(12, manager.getFoldAt(12).startLine);
        assertEquals(14, manager.getFoldAt(12).endLine);
    }

    @Test
    public void disabledManagerIgnoresToggles() {
        setRegions(2, 5);
        manager.setEnabled(false);
        assertFalse(manager.toggleFold(2));
        assertEquals(0, manager.getHiddenLineCount());
    }
}
