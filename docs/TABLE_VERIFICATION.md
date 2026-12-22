# RVR table and axis verification: consolidated plan and status

Consolidated 2026-12-22 from review2, review5, review8, review10, review12 and review14 (August 2026 working logs, now in `docs/archive/`) and the E11/E12 entries in `todo.md`. Read this first; open the archived logs only for per-address evidence.

Target ROM: `RVR_1998_x3 4g63t 21000011 md352553.hex` (the 21000012 AT twin has identical tables).
XML under work: `test/rvr/xml/ecuflash/new/21000011_1997-2001_RVR_X3_Mt__4g63t_dev.xml`, scalings in `RVRbase.xml` (same folder). `old/RVR_base.xml` is a frozen backup: do not edit.
No table or axis name from the internet-sourced XML is trusted until verified against the disassembly (todo E12).

## 1. Facts that are settled

- Call convention for the lookup helpers: first push = offset (FP+8), last push = bank (FP+6); the real address is `bank*0x10000 + offset`.
- Helpers: `table_lookup_interp` 0x14656 (130 call sites, 127 literal), `axis_lookup_interp` 0x14735 (83 sites, all literal), `table_lookup_indexed` 0x14854 (14), `table_read_indexed` 0x14880 (10), `table_3axis_interp_triple` 0x148a2 (2). `table_read_word_indexed_f1fc` 0x14838 and the triple wrapper 0x1497b have no direct callers.
- Selector arrays (17, at a 0x20 stride from 0x2d8ec): 4-byte entries `{word bank, word offset}`, indexed by `(F1FC & 7) << 2`. All 8 entries of every array are identical in this ROM, so the selector has no effect here. Four selector targets (0x11d58, 0x11d5a, 0x11d62, 0x11d6e) are plain data, not tables.
- Table header: byte 0 = input count (2 = one input, 3 = two inputs), byte 1 = bias, word at +2 = RAM index cell (0xF0C0..0xF0D4), 3D adds a word at +4 (second cell) and a byte at +6 (count of the F0C0 axis); data starts at +4 (2D) or +7 (3D). The six-byte header is `[RAM ptr1][RAM ptr2][element count]`.
- Axis record (`axis_lookup_record`): `{ +0 word out_cell, +2 word in_cell, +4 word count, +6 count x word breakpoints }`. It stores `(fraction << 8) | index` in the out cell. A table's cell pointer is the out cell of the axis lookup that must run first.
- Axis pairing: 61 axis records; out cells are 0xF0C0 (x40), 0xF0C2 (x12) and nine dedicated cells each with one writer routine (`throttle_body_update`, `fueling_lambda_update`, `map_tps_axis_update`, `iat_axis_update`, `tcu_rx_main_scheduler`, `calc_f110_f10e_via_table`, `calc_f118_via_table`). 54 of 114 tables pair uniquely by cell identity; 41 one-input tables with F0C0 are confirmed by control flow.
- Input cells: F10E/F10F = coolant temp, F118/F119 = air temp (MUT-confirmed); F116/F117 = raw air-temp ADC; F110/F111 probably raw coolant ADC. F170 is NOT confirmed as RPM. F0BA is a scratch cell the caller fills, so axes whose input is F0BA cannot be named from the cell alone.
- Lessons: check both address-bank prefix forms; decompiled C and the xref index each miss references on this region (confirm with raw disassembly); do not name a table from the XML's "likely RPM/Load" guess; byte plausibility plus a live caller are both needed.

## 2. Done

- Axis addresses (review2 Batch 1/2, review5 seeds #1, #2, #5, #6, #7a, #7b, #7e): corrected and recorded.
- Structs created and verified in Ghidra: `TableHeader`, `axis_lookup_record`, `table_2d_record`, `table_3axis_record`.
- XML edits 2026-11-16 (E11 parts 1 and 2): 35 axis addresses changed, 51 comments, 5 held-back tables resolved, 4 provisional tables added (two later judged BAD, see below). File passes a strict XML parse (358 `table` elements).
- State-table dispatch (old review8): `f502_state_table_dispatch` computed-call table decoded (21 states, record layout `[flags:16][pad:8][bank:8][offset:16]`); 18 handler functions created and named by `H8EcuStateTableDispatchAnalyzer` plus manual naming.
- review12 correction batches 1-5 applied to `RVRbase.xml`.

## 3. Open work, grouped by task

### A. Structural verification of every XML table (todo E12)
- First run: of 149 lookup tables, 80 OK-STRUCT, 39 BAD, 30 PLAUSIBLE. That run had two flaws (overlap check used XML-derived headers; static data typed 2D/3D counted as BAD). A corrected script was written but never run and is no longer in `ghidra_scripts`: rewrite it with a valid-header-only overlap check and an UNVERIFIED class.
- RESOLVED 2026-12-22: the 14 ROM-called headers with no body (0x11f5c, 0x11f64, 0x11f68, 0x11f70, 0x127a8, 0x12926, 0x12d70, 0x1319c, 0x131a0, 0x131a8, 0x131b0, 0x131c4, 0x131fa, 0x13212) were tried as XML tables and removed: opened in ECUFlash their cells are just the neighbouring headers' bytes (F0C0/F0C2 pointers, 03, FF), so they are packed header-only micro-records, not value tables. What the code does with them is still unexplained.
- Known real problems: remove `TABLE_3D_000127A8` (my addition; overlaps real tables) and the old `TABLE_2D_00012D70_O2Load` entry (duplicate of `TABLE_3D_00012D74`); `TABLE_3D_000131FA_TCU` has no lookup header; headers 131a0/131a8/131b0/131c4 not added because the bodies overlap other headers.
- Per table verdict still needed: CONFIRMED / PLAUSIBLE / UNVERIFIED / SUSPICIOUS, covering header, callers, inputs, output cell and logged name; compare ROM values with the July 2026 EvoScan logs for logged outputs. TCU tables first.

### B. Header, xref and element-count sweep (old review14)
1. Re-check zero-xref headers 0x2d0d2 and 0x2d1b4 under both bank-prefix forms and by grepping the `.c` dump.
2. Block of zero-xref headers 0x2d684, 0x2d69e, 0x2d6b4, 0x2d6da, 0x2d702, 0x2d71a, 0x2d730: classify as dead, indirectly reached, or wrongly shaped (SUSPECT, not REJECTED).
3. Sweep not finished for 0x2d74c..0x2d8d6 (about 15 addresses).
4. For unresolved addresses fall back to raw disassembly of candidate callers.
5. For the 33 xref-confirmed headers, compare the live element_count byte with the XML length.
6. Naming: 8 headers named from real callers (`hdr_maf_hz_raw`, `hdr_boost_error`, `hdr_post_start_enrich_rpm`, `hdr_idle_stepper_lookup` and `_2`, `hdr_map_tps_axis`, `hdr_octane_correction_axis`, `hdr_closedloop_eligibility`); about 66 remain, name only from a live caller.
7. Add a plate comment on zero-xref headers: "struct applied per XML claim, no live xref found".
8. Remaining queue: about 54 of the 78 index entries (0x2d080-0x2d8d6) from the old review12 section 4.

### C. Axis identity and naming (old review5)
- Open seeds: #3 (0x2d536 "Error" on Idle Error Correction needs a caller-based name), #4 (0x2d3ee/0x2d3fe scaling formula), #7d (0x2d0f6/0x2d100 "Boost Limit" RPM axis, parent table 0x11cee: zero direct xrefs, literal-push and byte searches all dead; needs an automated search), the 0x2d4c0 three-way naming conflict, the 7-address 0x12xxx trim-curve cluster, and F0C4/2d086 (header cell F0C4 is not RPM; do not rename 2d086 until its real consumer is found).
- Unchecked X-axis addresses (about 35) and Y-axis addresses 2d21e, 2d24e, 2d2b0, 2d0a0, 2d260, 2d656, 2d4d6, 2d2d2, 2d576 (2d100 is the Boost Limit Y axis, dead end as above). The addressless "TAR" axis on Knock Sensor Filter Maps 1-5 needs checking.
- Apply `axis_lookup_record` at those X and Y axis addresses (mechanical, no tracing needed). Open struct questions: does `table_2d_record` index_src always point at an axis result cell; `table_3axis_record` still needs a traced live caller.
- 0x13576 and 0x23cea need table classification, not axis identity.
- Axis and table NAMES and scaling formulas are inferred, not verified (RPM, load, temp, TPS, battery). Needs a second source (live logging in ECUFlash or a trusted definition).

### D. Convention-B pairing and writers (old review10)
- 79 NOT-PAIRED/UNVERIFIED tables: re-run the writer search now that EP-banked SEGMENTOP works (confirm it unblocks `0xF0C8`-class reads, not only the function it was tested on).
- Re-run `h8539_audit_axis_data_length.py` steps 4 and 5 after the `read_axis_count` fix and diff against saved output.
- Optionally report the resolved axis address for PAIRED tables in `verify_table_pairing`, and add a mode-byte sanity check to `h8539_find_convention_b_writers.py`.
- Review the 5 mode 0x00 / off-chip `value_ptr` tables (0xF0C0 range check failed): likely wrong header addresses, not blocked cases. The "five suspect tables" list in the old review10 names only four (0x12955, 0x12AEB, 0x12D75, 0x11F04); re-derive the fifth.
- Four tables I changed (0x11834, 0x118a0, 0x11894, 0x12860) conflict with the scraper pairing (F0C0 axes 2d218/2d0f0/2d180 versus header cells F0D0/F0C8). Check against their callers; the stale comment under `TABLE_2D_00011834_Knock` still describes the MAF axis.

### E. Typed references (todo E11 step 4 / P5)
- Create real data references from call sites to the resolved tables and apply record types (byte-table versus word-table headers differ). Check layouts against the ROM before typing hundreds of calls. Read-only report first; get approval before writing.
- Selector arrays: check the other ROMs, where the 8 slots may differ (P7).

### F. Dispatch subsystem (old review8)
- `f502_state_index_update` (0x27f60) is not investigated; it would explain what drives state selection.
- The other 13 functions in the old 17-function zero-caller cohort (from the deleted review6) are unchecked.
- `DAT_0001f1fe` is checked by states 9, 14 and 15 and written by state 8: document it as a bitfield if the subsystem is revisited.
- The 18 handler names are in `docs/archive/review8.md`.

### G. Import script (old review11, deleted)
- The `h8539_import_tables_xml2.py` split-marker plan was never implemented and is now unnecessary for the header question (answered above). Re-decide only if the scraper is used again.

## 4. Where the evidence is

- Full per-address logs: `docs/archive/review2.md` (address verification, Batch 1/2, method), `docs/archive/review5.md` (axis identity seeds, struct definitions), `docs/archive/review10.md` (Convention B), `docs/archive/review14.md` (header sweep plus review12 batches), `docs/archive/review8.md` (state-table dispatch, condensed).
- Deleted logs (review3, 4, 6, 7, 9, 11, 13) are in git history; their results live in `todo.md`, `CHANGELOG.md` and `docs/STATUS.md`.

## Header-only micro-records: what the code does with them (2026-12-22)
- ROM data, read through table_lookup_interp (0x14656); never written at run time. The helper reads data[4+idx], data[5+idx] (+bias byte), so the body length comes from the axis, not the header.
- Traced two:
  - 0x11f70 (closedloop_eligibility_check): axis 0x2d0c0 (in F170, 6 breakpoints 0x300-0x800). Result x4 is compared with the counter EF74 (cleared when entry conditions fail); below threshold sets F076=0xFFFF. In mode 1 the code compares against constant 0xA4E (=10) instead. Body bytes read are 03 14 F0 C0 F0 C2 (next header), giving thresholds 12, 80, 960, 768, 960, 776 vs 10.
  - 0x12d70 (o2_upstream/downstream_enable_check, calc_load_correction_f10e): axis 0x2d09a (in F170, 16 breakpoints 128-1536). Result is limited via helper 0x14036 with EA6 then compared with F186 to enable the O2 sensor. Body is the next header then zeros.
- 0x131c4, 0x131fa, 0x13212 are only called from tcu_* code (unused on this manual car). 0x1319c-0x131b0 feed the idle-speed (isc_*) calculations, not traced.
- Status: unresolved. Tagged H8539F-TABLE-DEGENERATE and named degen_* in Ghidra; in the XML they sit in four "Degenerate - ..." categories (closed-loop/O2 gating, idle speed control, correction and blend inputs, transmission) (do not tune; bodies are the next header).
