# Changelog

Release notes of earlier versions are on the [releases page](https://github.com/lifs-tools/jgoslin/releases).

## 2.4.0 (not released yet)

jgoslin 2.4.0 writes the chains of molecular species in a fixed order, is safe to use from several threads from the first name on, and parses 5 to 6 times faster.

### Changes to check when upgrading

- **Normalized names of molecular species can change.** On this level (`_`), the positions of the chains are not known, so names that differ only in the order of the chains describe the same lipid. jgoslin used to keep the order of the input. If you store normalized names or compare them with older results, normalize them again.

  | Input | 2.3.0 | 2.4.0 |
  |---|---|---|
  | `PC 18:1_16:0` | `PC 18:1_16:0` | `PC 16:0_18:1` |
  | `PC 18:1/16:0`, written on molecular species level | `PC 18:1_16:0` | `PC 16:0_18:1` |
  | `PC 16:0_O-18:1` | `PC 16:0_O-18:1` | `PC O-18:1_16:0` |
  | `TG 18:1_18:0_16:0` | `TG 18:1_18:0_16:0` | `TG 16:0_18:0_18:1` |
  | `TG 48:1-FA16:0` | `TG 32:1_16:0` | `TG 16:0_32:1` |

  - The chains of glycerolipids and glycerophospholipids are ordered: ethers (`O-`, then `P-`) before acyl chains, then by the number of C-atoms and double bonds. If these are equal, the chain with the lower mass comes first.
  - The order stays where it has a meaning, for example in sphingolipids, in `WE` and `NA`, and in `TG 16:0_36:3`, where only one chain is known.
  - Names on sn-position level and the more specific levels, and the parsed objects (`getFaList()`), do not change.
  - There is no option for the old order. The other Goslin implementations do not use this order yet, see [goslin #90](https://github.com/lifs-tools/goslin/issues/90).
- **The lookup tables of `Headgroup` are read-only.** The public fields `StringCategory`, `StringClass` and `ClassString` are now declared as `Map` instead of `HashMap`, and `exceptionHeadgroups` as `Set` instead of `HashSet`. Code that uses these fields directly must be recompiled. Code that modifies them now fails with an `UnsupportedOperationException`.
- **Subclasses of `Parser`** must not modify the protected grammar tables. All parsers with the same default grammar now share them.

### Fixed

- **Wrong classes when parsing on several threads:** if the first names were parsed on several threads at the same time, valid names could get the class `UNDEFINED` ([goslin #89](https://github.com/lifs-tools/goslin/issues/89)). Parsing a name in advance to avoid this is no longer necessary.

### Faster

- **Parsing** takes about a fifth to a sixth of the time and a third of the memory allocation: 11 instead of 54 µs per name with `SwissLipidsParser`, 65 instead of 425 µs with `LipidParser` (measured on one machine with Java 21).
- **Creating parsers:** each default grammar is read only once. Every `LipidParser` after the first takes about 2 ms instead of about 50 ms.

### Dependencies

- `jgoslin-parsers`: opencsv 5.12.0, spring-core 5.3.39 and jackson-annotations 2.23.
- `jgoslin-cli`: logback 1.2.13, which contains a security fix, and commons-cli 1.11.0.
