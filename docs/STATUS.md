# Project status and where things live (2026-12-22)

Start here. This replaces the older handovers (kept in `docs/archive/`).

## What this repo is
A Ghidra processor module for the Mitsubishi H8/500 family (main target H8/539F) plus
analyzers, setup scripts and the reverse-engineering notes for the RVR X3 (4G63T) ECU ROMs
21000011 and 21000012. ROMs and decompiler exports are **not** kept in git.

## Working rules
- Ask before committing, pushing or deleting. Commits so far are local only; nothing from
  December is pushed.
- Ghidra address = XML address. ROM file offset = address - 0x10000. The `.hex` ROM files are
  raw binaries (import as Raw Binary, H8/539F, base address 0x10000).
- Only rename where there is evidence; otherwise add a comment starting `YYYY-MM-DD [Ghidra]`.
- Analyzer jar goes in `Ghidra/Processors/h8/lib/h8539f-analyzers.jar`; replace it only while
  Ghidra is closed. The cspec/slaspec live in `h8/data/languages`.
- Scripts run through the MCP bridge execute on Ghidra's UI thread and deadlock auto-analysis.
  Run `h8539_ecu_master_setup.py` from Script Manager instead.

## Import and setup pipeline
1. Import the ROM as Raw Binary, language `H8:BE:32:H8539F`, base 0x10000. Do not click Analyze.
2. Run `ghidra scripts/h8539_ecu_master_setup.py` (RAM block, context registers, page-0 mirror,
   vector table, auto-analysis, gap report, disassembly triage, and a final step that retries any
   function that fails to decompile as `__stdcall_ns`).
3. Run `ghidra scripts/h8539_import_tables_xml2.py` for the EcuFlash XML labels and table scraper.
4. Optional: `ghidra scripts/H8PortNames.java`.
Check the installed copies of these scripts in `%USERPROFILE%\ghidra_scripts` match the repo.

## Analyzers (`h8/data/src/main/java/h8539f`)
Chip level: Memory Map, Function Purge, ExtraPop/Return Purge, Purge Enforcement, Frame Pointer
Parameter, Preserved Registers (call-graph, no-stack, 32-bit return and saved-register modes).
ECU specific: ECU Table Access, ECU State Table Dispatch.
**Stack Parameter Repair** (new, off by default, dry-run on by default): compares each hand-set
signature with the stack offsets the code reads via `@(N,FP)` and moves or adds stack
parameters. Register-bound parameters are only reported. It never touches functions without a
user-defined signature, so it finds nothing on a fresh import.

## State of the work (December 2026)
- SLEIGH flag semantics fixed for cmp:e, sub/subx, addx, neg, tst (commit 98cc99c2). Brute force
  test of add, sub and same-size cmp:g (register and immediate, byte and word) against all 14
  conditional branches: no mismatches. Mixed-size cmp:g forms are marked unconfirmed in the
  slaspec; memory-operand forms and other flag instructions were not tested.
- Annotated RVR 21000011 project file `...hex.5_readable`: stack repair applied (5 offsets
  corrected, 10 parameters added, 3 register parameters moved to Stack[4]); 0 decompile failures;
  decompiler artifacts 421 -> 352. The 10 added parameters are named `param_N` with guessed
  types and still need review. `swap_invert_high_byte` is reported only.
- Fresh imports of 21000011 and 21000012 give 665 functions and, after the retry step, 0 decompile
  failures.
- Known limits: no byte sub-registers in the slaspec (byte returns show `CONCAT11(extraout...)`
  in about 8 places); about 40 functions still show `in_stack`; the PR #9522 far-pointer join is
  not in stock Ghidra.

## Live research notes (still in place)
- `todo.md`: long-running log; the checklist at the top is the work list. Some entries are stale.
- `docs/TABLE_VERIFICATION.md`: consolidated plan and open items for RVR table/axis verification (start here for table work). `docs/archive/review2/5/8/10/14.md` hold the per-address evidence; `review.md` is the SLEIGH-vs-ana.cpp log and index.
- `mut_verification_status.md`: MUT actuator-test mapping.
- `test/rvr/RVR_INVESTIGATION_STATUS.md`: RPM, fuel cut, fault flags and speed-sensor findings for the
  car's 5000-6000 rpm problem, with the test plan.
- `h8/data/languages/NOTES.TXT`, `CHANGELOG.md`, `h8539f-instruction-table.md`: reference.

## XML conventions (RVR)
- Working XML: `test/rvr/xml/ecuflash/new/21000011_1997-2001_RVR_X3_Mt__4g63t_dev.xml`
  with scalings in `RVRbase.xml`. Validate with a real XML parser before replacing.
- 2D table header = 4 bytes before data, 3D = 7 bytes, 1D scalars none. Axis record = 6-byte
  header (output pointer, input pointer, count) then big-endian 16-bit words.
- The AT twin 21000012 has identical tables; only switch bits differ.

## Archive (`docs/archive`)
Superseded handovers and closed review threads. Nothing there is needed to continue work.
