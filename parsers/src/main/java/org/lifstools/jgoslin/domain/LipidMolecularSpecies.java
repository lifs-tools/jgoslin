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
package org.lifstools.jgoslin.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Molecular species level according to the 2020 update of the Liebisch shorthand
 * nomenclature.
 * @author Dominik Kopczynski
 * @author Nils Hoffmann
 * @see LipidLevel
 */
public class LipidMolecularSpecies extends LipidSpecies {

    /**
     * Classes with three chains in their name, of which the last one is bound
     * to the nitrogen of the head group.
     */
    private static final Set<String> N_ACYL_CHAIN_LAST = Set.of("NAPE", "PS-NAc");

    /**
     * Order of the chains on molecular species level: ether before ester
     * chains, then by number of C-atoms and of double bonds, as they are
     * written in the name. Mass and name make the order independent of the
     * input for chains that only differ in their functional groups.
     */
    private static final Comparator<FattyAcid> MOLECULAR_SPECIES_ORDER = Comparator
            .comparingInt((FattyAcid fatty_acid) -> bondTypeRank(fatty_acid.lipidFaBondType))
            .thenComparingInt(fatty_acid -> fatty_acid.computeAndCopyElements().get(Element.C))
            .thenComparingInt(FattyAcid::getNDoubleBonds)
            .thenComparingDouble(fatty_acid -> fatty_acid.computeAndCopyElements().getMass())
            .thenComparing(fatty_acid -> fatty_acid.toString(LipidLevel.MOLECULAR_SPECIES));

    // the constants of LipidFaBondType are declared in a different order
    private static int bondTypeRank(LipidFaBondType bondType) {
        return switch (bondType) {
            case ETHER_PLASMANYL -> 0;
            case ETHER_PLASMENYL -> 1;
            case ETHER, ETHER_UNSPECIFIED -> 2;
            default -> 3;
        };
    }

    public LipidMolecularSpecies(Headgroup _headgroup, KnownFunctionalGroups knownFunctionalGroups) {
        this(_headgroup, Collections.emptyList(), knownFunctionalGroups);
    }

    public LipidMolecularSpecies(Headgroup _headgroup, Collection<FattyAcid> _fa, KnownFunctionalGroups knownFunctionalGroups) {
        super(_headgroup, _fa, knownFunctionalGroups);
        info.setLevel(LipidLevel.MOLECULAR_SPECIES);
        for (FattyAcid fatty_acid : _fa){
            if (fa.containsKey(fatty_acid.getName())) {
                throw new ConstraintViolationException("FA names must be unique! FA with name " + fatty_acid.getName() + " was already added!");
            }
            fa.put(fatty_acid.getName(), fatty_acid);
            faList.add(fatty_acid);
        }
        

        // add 0:0 dummys
        for (int i = _fa.size(); i < info.totalFa; ++i) {
            FattyAcid fattyAcid = new FattyAcid("FA" + Integer.toString(i + 1), knownFunctionalGroups);
            fattyAcid.position = -1;
            fattyAcid.unresolvedHiddenFa = (1 < _fa.size() && _fa.size() < info.possFa);
            info.add(fattyAcid);
            fa.put(fattyAcid.getName(), fattyAcid);
            faList.add(fattyAcid);
        }
    }

    public String buildLipidSubspeciesName() {
        return buildLipidSubspeciesName(LipidLevel.NO_LEVEL);
    }

    public String buildLipidSubspeciesName(LipidLevel level) {
        if (level == LipidLevel.NO_LEVEL) {
            level = LipidLevel.MOLECULAR_SPECIES;
        }

        String fa_separator = (level != LipidLevel.MOLECULAR_SPECIES || headGroup.getLipidCategory() == LipidCategory.SP) ? "/" : "_";
        StringBuilder lipid_name = new StringBuilder();
        lipid_name.append(headGroup.getLipidString(level));

        String fa_headgroup_separator = (headGroup.getLipidCategory() != LipidCategory.ST) ? " " : "/";

        switch (level) {
            case COMPLETE_STRUCTURE, FULL_STRUCTURE, STRUCTURE_DEFINED, SN_POSITION -> {
                if (faList.size() > 0) {
                    lipid_name.append(fa_headgroup_separator);
                    int i = 0;

                    for (FattyAcid fatty_acid : faList) {
                        if (i++ > 0) {
                            lipid_name.append(fa_separator);
                        }
                        lipid_name.append(fatty_acid.toString(level));
                    }
                }
            }
            default -> {
                List<FattyAcid> chains = faList.stream().filter(fatty_acid -> fatty_acid.numCarbon > 0).toList();
                if (isChainOrderWithoutMeaning()) {
                    chains = chains.stream().sorted(MOLECULAR_SPECIES_ORDER).toList();
                }
                String separator = fa_headgroup_separator;
                for (FattyAcid fatty_acid : chains) {
                    lipid_name.append(separator).append(fatty_acid.toString(level));
                    separator = fa_separator;
                }
            }
        }
        return lipid_name.toString();
    }

    /**
     * Returns true, if the chains can be written in any order on molecular
     * species level. The shorthand nomenclature defines the order by C-atoms
     * for glycerolipids and glycerophospholipids. In the other categories, the
     * order tells the chains apart, e.g. the long chain base or the alcohol of
     * a wax ester comes first. The same applies to lipids for which only some
     * chains are known, e.g. TG 16:0_36:3, where the sum of the other chains
     * comes last.
     */
    private boolean isChainOrderWithoutMeaning() {
        LipidCategory category = headGroup.getLipidCategory();
        return (category == LipidCategory.GL || category == LipidCategory.GP)
                && !N_ACYL_CHAIN_LAST.contains(headGroup.getClassName())
                && faList.stream().noneMatch(fatty_acid -> fatty_acid.unresolvedHiddenFa);
    }

    @Override
    public LipidLevel getLipidLevel() {
        return LipidLevel.MOLECULAR_SPECIES;
    }

    @JsonIgnore
    @Override
    public ElementTable getElements() {
        ElementTable elements = headGroup.getElements();

        // add elements from all fatty acyl chains
        faList.forEach(fatty_acid -> {
            elements.add(fatty_acid.computeAndCopyElements());
        });

        return elements;
    }

    @Override
    public String getLipidString() {
        return getLipidString(LipidLevel.NO_LEVEL);

    }

    @Override
    public String getLipidString(LipidLevel level) {
        switch (level) {
            case NO_LEVEL, MOLECULAR_SPECIES -> {
                return buildLipidSubspeciesName(LipidLevel.MOLECULAR_SPECIES);
            }
            case CATEGORY, CLASS, SPECIES -> {
                return super.getLipidString(level);
            }

            default -> throw new IllegalArgumentException("LipidMolecularSpecies does not know how to create a lipid string for level " + level.toString());
        }
    }
}
