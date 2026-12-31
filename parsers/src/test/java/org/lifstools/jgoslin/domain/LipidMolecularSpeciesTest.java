/*
 * Copyright 2022 Nils Hoffmann.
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
package org.lifstools.jgoslin.domain;

import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.lifstools.jgoslin.parser.LipidParser;

/**
 * Tests the order of the chains in names on molecular species level, see
 * https://github.com/lifs-tools/goslin/issues/90.
 */
public class LipidMolecularSpeciesTest {

    private static final LipidParser PARSER = new LipidParser();

    private static String molecularSpeciesName(String name) {
        return PARSER.parse(name).getLipidString(LipidLevel.MOLECULAR_SPECIES);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        // number of C-atoms
        "PC 16:0_18:1, PC 16:0_18:1",
        "PC 18:1_16:0, PC 16:0_18:1",
        "PC 18:1/16:0, PC 16:0_18:1",
        "PC 18:1(9Z)/16:0, PC 16:0_18:1",
        "DG 18:1/0:0/16:0, DG 16:0_18:1",
        // then number of double bonds
        "TG 18:1_18:0_16:0, TG 16:0_18:0_18:1",
        "TG 18:3_16:0_18:1, TG 16:0_18:1_18:3",
        "CL 18:2_18:1_18:0_16:0, CL 16:0_18:0_18:1_18:2",
        // then the remaining elements
        "PC 18:1;O_18:1, PC 18:1_18:1;O",
        // C-atoms are counted as they are written, including branches
        "PC 18:0;5Me/18:0, PC 18:0_19:0",
        // the numbers are compared as numbers
        "PC 10:0_8:0, PC 8:0_10:0",
        // chains that are part of the head group stay there
        "PE-N(FA 14:0) 20:0/10:0, PE-N(FA 14:0) 10:0_20:0"
    })
    public void sortsChains(String name, String expected) {
        assertEquals(expected, molecularSpeciesName(name));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "PC 16:0_O-18:1, PC O-18:1_16:0",
        "PC 16:0/P-18:0, PC P-18:0_16:0",
        "PE P-16:0_O-18:0, PE O-18:0_P-16:0",
        "TG 16:0_18:1_O-18:0, TG O-18:0_16:0_18:1",
        "TG O-18:1_O-16:0_18:1, TG O-16:0_O-18:1_18:1"
    })
    public void sortsEtherChainsBeforeEsterChains(String name, String expected) {
        assertEquals(expected, molecularSpeciesName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // the long chain base comes first
        "Cer 18:1;O2/16:0",
        // the alcohol and the amine come before the fatty acyl
        "WE 18:0_16:0",
        "NA 18:0_16:0",
        // the known chain comes before the sum of the other chains
        "TG 24:0_16:0",
        "TG 18:0_42:2",
        // the last chain is bound to the nitrogen
        "NAPE 20:0_18:0_14:0",
        "PS-NAc 20:0_18:0_14:0"
    })
    public void keepsOrderThatHasAMeaning(String name) {
        assertEquals(name, molecularSpeciesName(name));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
        "TG 48:1-FA16:0, TG 16:0_32:1",
        // the known chain can be longer than the sum of the others
        "TG 40:0-FA24:0, TG 24:0_16:0"
    })
    public void writesKnownChainBeforeSumOfOtherChains(String name, String expected) {
        LipidAdduct lipid = PARSER.parse(name);

        assertEquals(expected, lipid.getLipidString());
        assertEquals(lipid.getSumFormula(), PARSER.parse(expected).getSumFormula());
    }

    @Test
    public void writingTheNameDoesNotChangeTheLipid() {
        LipidAdduct lipid = PARSER.parse("PC 18:1(9Z)/16:0");
        lipid.getLipidString(LipidLevel.MOLECULAR_SPECIES);

        assertEquals("PC 18:1(9Z)/16:0", lipid.getLipidString());
        assertEquals("PC 18:1/16:0", lipid.getLipidString(LipidLevel.SN_POSITION));
        assertEquals(List.of(18, 16), lipid.getLipid().getFaList().stream().map(FattyAcid::getNumCarbon).toList());
        assertEquals("C42H82NO8P", lipid.getSumFormula());
    }

    @Test
    public void sortedNameIsReadAsTheSameLipid() {
        LipidAdduct lipid = PARSER.parse("PC 18:1_O-16:0");
        LipidAdduct sorted = PARSER.parse(lipid.getLipidString());

        assertEquals("PC O-16:0_18:1", lipid.getLipidString());
        assertEquals("PC O-16:0_18:1", sorted.getLipidString());
        assertEquals(lipid.getSumFormula(), sorted.getSumFormula());
        assertEquals(lipid.getLipidString(LipidLevel.SPECIES), sorted.getLipidString(LipidLevel.SPECIES));
    }
}
