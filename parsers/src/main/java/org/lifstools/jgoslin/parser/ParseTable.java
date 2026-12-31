/*
 * Copyright 2021 Dominik Kopczynski, Nils Hoffmann.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.lifstools.jgoslin.parser;

import java.util.Arrays;

/**
 * The dynamic programming table of {@link Parser#parse_regular} for one text.
 * A cell holds the rules that produce the section of the text with the given
 * first character and length, each with the node of its derivation.
 *
 * <p>
 * Cells must be filled by increasing length and then by increasing start, so
 * that they are next to each other in plain arrays.</p>
 *
 * @author Nils Hoffmann
 */
final class ParseTable {

    private final int n;
    // the entries of a cell are at cellStart[cell] to cellStart[cell + 1] - 1
    private final int[] cellStart;
    private int cells = 0;

    int[] entryRules;
    int[] entryNodes;
    private int entries = 0;

    // node content: a pair of rules and their nodes, or a character, its rule and no nodes
    private int[] rules1;
    private int[] rules2;
    private int[] lefts;
    private int[] rights;
    private int nodes = 0;

    // the current cell, and per rule the last cell that contains it
    private final int[] lastCell;
    private final int[] currentRules;
    private final int[] currentNodes;
    private int currentSize = 0;

    ParseTable(int textLength, int numberOfRules) {
        n = textLength;
        cellStart = new int[Math.toIntExact((long) n * (n + 1) / 2 + 1)];
        entryRules = new int[32 * n];
        entryNodes = new int[32 * n];
        rules1 = new int[16 * n];
        rules2 = new int[16 * n];
        lefts = new int[16 * n];
        rights = new int[16 * n];
        lastCell = new int[numberOfRules];
        currentRules = new int[numberOfRules];
        currentNodes = new int[numberOfRules];
    }

    int addNode(int rule1, int rule2, int left, int right) {
        if (nodes == rules1.length) {
            int length = 2 * nodes;
            rules1 = Arrays.copyOf(rules1, length);
            rules2 = Arrays.copyOf(rules2, length);
            lefts = Arrays.copyOf(lefts, length);
            rights = Arrays.copyOf(rights, length);
        }
        rules1[nodes] = rule1;
        rules2[nodes] = rule2;
        lefts[nodes] = left;
        rights[nodes] = right;
        return nodes++;
    }

    boolean currentCellContains(int rule) {
        return lastCell[rule] == cells + 1;
    }

    void addToCurrentCell(int rule, int node) {
        lastCell[rule] = cells + 1;
        currentRules[currentSize] = rule;
        currentNodes[currentSize++] = node;
    }

    /**
     * Stores the current cell and starts the next one.
     *
     * <p>
     * The entries are sorted like the keys of a {@link java.util.HashMap}: by
     * bucket, then in the order in which they were added. The first derivation
     * that is found for a rule is used, so this order decides how ambiguous
     * names are read.</p>
     */
    void finishCell() {
        if (entries + currentSize > entryRules.length) {
            int length = Math.max(2 * entryRules.length, entries + currentSize);
            entryRules = Arrays.copyOf(entryRules, length);
            entryNodes = Arrays.copyOf(entryNodes, length);
        }
        int buckets = 16;
        while (currentSize > buckets / 4 * 3) {
            buckets *= 2;
        }
        for (int i = 0; i < currentSize; ++i) {
            int rule = currentRules[i];
            int bucket = bucket(rule, buckets);
            int pos = entries + i;
            while (pos > entries && bucket(entryRules[pos - 1], buckets) > bucket) {
                entryRules[pos] = entryRules[pos - 1];
                entryNodes[pos] = entryNodes[pos - 1];
                --pos;
            }
            entryRules[pos] = rule;
            entryNodes[pos] = currentNodes[i];
        }
        entries += currentSize;
        currentSize = 0;
        cellStart[++cells] = entries;
    }

    private static int bucket(int rule, int buckets) {
        return (rule ^ (rule >>> 16)) & (buckets - 1);
    }

    /**
     * Returns the index of a cell.
     *
     * @param start the index of the first character
     * @param length the number of characters minus one
     */
    int cell(int start, int length) {
        return (int) ((long) length * (2L * n - length + 1) / 2) + start;
    }

    int firstEntry(int cell) {
        return cellStart[cell];
    }

    int endEntry(int cell) {
        return cellStart[cell + 1];
    }

    int rule1(int node) {
        return rules1[node];
    }

    int rule2(int node) {
        return rules2[node];
    }

    int left(int node) {
        return lefts[node];
    }

    int right(int node) {
        return rights[node];
    }
}
