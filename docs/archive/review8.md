> CONDENSED 2026-12-22 from the 306-line working log (full text in git history). Kept: the mechanism, the final function names, and the open items.
> Record layout is [flags:16][pad:8][bank:8][offset:16] (bank = raw[3]). 21 states; all handler functions now exist and are named. review6.md was deleted.

COMPUTED-CALL STATE-TABLE DISPATCH: f502_state_table_dispatch AND ITS
UNRESOLVED HANDLER TARGETS
====================================================================

GOAL: review6.md's zero-caller cohort sweep (17 functions, confirmed via
get_xrefs_to with zero references of any kind) was correct given what it
checked -- but "zero references Ghidra can see" is not the same as "zero
callers." This file documents a real, confirmed computed-call dispatch
mechanism that Ghidra's static xref analysis cannot see through, which
explains at least 4 of those 17 "dead" functions and additionally surfaces
17 more handler targets that were not disassembled as functions at the time (created and named later, see the NAMING PASS COMPLETE log entry).

--------------------------------------------------------------------
THE MECHANISM (confirmed, not guessed -- cross-checked against an existing
Ghidra bookmark at 0x27ed4/0x136e2 plus independent byte-level decode)
--------------------------------------------------------------------
f502_state_table_dispatch (0x27e9c) reads a state byte from RAM at 0xf502,
splits on `cmp:g.b #0xc,@0xf502` (0x27eb2) into two contiguous sub-tables,
computes `mulxu.w #6,Rn` to index by 6-byte record, and calls the resolved
handler via `pjsr @R0` at 0x27ed4 -- a genuine computed indirect SUBROUTINE
call, not a jump table Ghidra's own jump-table recovery would catch.

Two sub-tables:
  - state < 12: base 0x1369a, 12 records (states 0-11)
  - state >= 12: base 0x136e2, 9 records (states 12-20)

Record format, 6 bytes: [flags:16][pad:8, constant 0x00][bank:8, constant 0x02][handler-offset:16]. Real target address = bank<<16 | offset.

Companion function f502_state_index_update (0x27f60) almost certainly
writes the 0xf502 state byte that drives this dispatch -- not yet
investigated in this file, worth a look when picking this back up.


--------------------------------------------------------------------
OUTCOME (2026-08-09): 17 handler functions created by H8StateTableDispatchAnalyzer plus 1 pre-existing (0x28038), all named

Final name list:
  0x27fe5  f502_state12_const_deny2_stub
  0x27fea  f0f8_bit6_efa2_phase_gate_check
  0x28038  f1ec_torque_f17a_multi_zone_gate_check  (was already a function,
           just unnamed -- only this one predates the analyzer)
  0x280be  f340_bit0_clear_check
  0x280d3  f502_state6_const_hold1_stub
  0x280d8  f502_state7_const_hold1_stub
  0x280dd  f1fe_f00c_timer_calc_gate_check  (largest/most complex, 116
           bytes -- writes DAT_0001f00c, a likely timer/count reload)
  0x28151  f1fe_bit5_clear_reset_f09a_check
  0x2816c  f1f2_bit7_f3a4_bit10_gate_check
  0x28192  f1fe_bit1_clear_check
  0x281a1  f1fe_bit6_clear_check
  0x281b6  ef92_f12e_range_gate_check
  0x281e4  flag102ea_f4d6_bit2_gate_check
  0x28210  f502_state18_const_hold1_stub
  0x28215  f1f2_bit13_f4ae_mask0a_gate_check
  0x28234  f1f2_bit13_f4ae_mask05_gate_check  (near-identical to state 19,
           different mask on same DAT_0001f4ae byte)
  0x28253  f502_state10_const_hold1_stub
  0x28258  f1f4_eedc_f202_gate_check
No parameter/return typing changes were needed or made: all 18 are (void)
with no FP-relative parameters (confirmed in the earlier decompile dump),
so there is nothing for H8FramePointerParamAnalyzer to do for this batch,
and Ghidra's own inferred return types (undefined2/bool) already match
the convention used by the 3 pre-existing named siblings, so those were
left alone rather than force a more specific type not actually evidenced
by the decompile.

OPEN ITEMS:
  1. f502_state_index_update (0x27f60) not investigated: it would explain what drives state selection.
  2. The other 13 functions of the old 17-function zero-caller cohort (from the deleted review6.md) are unchecked; nothing ties them to this mechanism.
  3. DAT_0001f1fe is checked by states 9, 14 and 15 and written by state 8: document it as a bitfield if this subsystem is revisited.
