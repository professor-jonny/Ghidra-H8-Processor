# RVR X3 (21000011): car investigation, consolidated status

Consolidated 2026-12-22 from `HANDOFF_2026-11-27.md`, `..27b.md`, `..27c.md` (written 2026-11-27, now in `docs/archive/`). Where the three disagreed, the later one is used. Read with `todo.md` section F and `docs/STATUS.md`.

Rules: do not commit, push or delete without the owner's go-ahead. File offset = Ghidra/XML address - 0x10000. Ghidra program: `RVR_1998_x3 4g63t 21000011 md352553.hex`.
Tool notes: Ghidra inline scripts are Java (fully qualified class names, no `var`, `println`; `search_functions` takes a plain substring). MUT table: 256 big-endian uint16 RAM addresses at ROM 0x2FAD0 (engine) and 0x2FCD0 (TCU); cell address = 0x2FAD0 + id*2; IDs up to 0xBF read one byte, above that two (wire byte order unverified). Never put `->` or `>` inside an XML Notes attribute. VR4 and Evo originals fail to open ("requires upgrade"); use the `_dp0_work` copies read-only.

## 1. The problem
The owner's car is sluggish from about 5000 rpm up. Around 6000 rpm it sometimes stutters or cuts, the note changes, and it can feel switched off. It struggles to reach 6000 rpm when driving, so the rev limit (about 7400 rpm per the owner, about 7500 per the ROM) is not involved. Boost holds at 1 bar on the owner's gauge. EvoScan also showed a stored speed sensor fault, possibly old. No log covers the stutter; the highest WOT rpm logged is about 5530.

## 2. Car facts (from the owner)
- MAF-based, load-based ECU. No MAP sensor and no boost reading in the ECU. No post-cat O2 sensor (`O2Sensor2`, 0x3C, reads a constant 0/0.02 V: unconnected).
- A wastegate bleed valve: about 12-14 psi normally; when the solenoid changes state, boost is limited to 0.5 bar. On 91 fuel the valve stays closed (0.5 bar) and the wastegate duty still read 100% from memory.
- Gearbox of the old logs is unknown. Ratio analysis was inconclusive (Nov 26 logs about 50 rpm per km/h; July 2026 log spread 20-80; SampleLog1/2 in `logs/new` have ratios of 90-120 and look like another car).

## 3. Verified against logs (2026-11-26) and the ROM
- Valid rows: RPM (ID 21, x*31.25), TPS, timing, battery, baro, MAF Hz (0x1A, x*6.25), airflow per rev, ECU load, injector pulse width, AFR target, front O2, O2 feedback trim, low-cell LTFT, knock sum.
- Idle is steady (about 750 rpm, spread 12, short-term trim near 0, learned trim about -4 to -5%, short-term trim saturates at +-16.8%). At WOT the ECU is open loop (short-term trim 0, O2 about 0.95 V, timing 15-20 deg, pulse width up to 16 ms).
- Load falls above about 4750 rpm (about 159 to 141 at 5190 in November; about 135 to 122 in July) with MAF flat. July peak load was about 15% lower than November (octane learned about 96% against 99-100%).
- Pulls in the logs end with the driver lifting for gear changes; they show no ECU cut. Knock sum counts up in bursts (9-13 per log) under load; November peak 14-18 against 7 in July. Unproven whether it is real knock.

## 4. ROM findings
### Temperature
Coolant ADC F10A -> slew F10C -> table 0x132f8 (axis 0x1339e) -> F10E (MUT 0x10, degC+40); F110 = unfiltered (MUT 0x12, formerly "EGRTemp", renamed CoolantTempFast). Intake air ADC F116 -> table 0x134e6 (axis 0x13576) -> F118 (MUT 0x11). MUT 0x07 and 0x3A are raw 8-bit ADC counts. MUT 0x38 family (MAP/JDMMAP/GMMAP/MAPScaled/MATScaled) and dummy-cell IDs (F0BB/F0BA) are constant: logging off. Renames and comments are saved in Ghidra.

### Input status words (MUT 0x00-0x03; the old "Tephra 2-byte" items)
Not RPM, load or airflow: 16-bit digital input status words built by `compose_status_words_f0f6_fc` (0x15343) from Port B switch inputs, sampled through a PC0/PC1 multiplexer (`propagate_flag_fe96_to_f0d8_db`, 0x16160) into F0D8-F0DB (= MUT 0xB0-0xB3).
- Word 1 = F0F6/F0F7 (ID 01 high byte, ID 00 low). Bits (! = active low): 0=!B0.2 1=!PBDR.7 3=B1.4 4=!B1.2 5=B2.3 6=!B0.0 7=B3.0 8=B1.3 9=!P6.3 10=!P7.1 11=B3.2 12=B0.3 13=B0.4 14=!B3.1 15=B2.4 (bit 2 not set). Bit 11 gates `knock_octane_f0e6_bit3_gate_dispatch` (0x284e6).
- Word 2 = F0FC/F0FD (ID 03 high, ID 02 low). Bits: 0=B1.3 1=B2.2 2=!B2.1 3=!B1.3 4=B3.3 5=P7.3 6=!B2.2 7=!B2.1 9=B0.2.
- Ghidra labels: `input_status_word_f0f6`, `input_status_word_f0fc`, `portb_mux_grp0..3`. Which physical switch is which bit is NOT identified. Readers of F0F6: `compose_status_word_f0f8` (0x21005), `compose_status_words_f0f6_fc`, the knock gate, `sci1_protocol_state_machine` (0x287c4); `compose_status_word_f102` (0x15497) also reads B0-B3 and is untraced.
- Wiring PDF (professor-jonny/ecurom, "RVR X3 ECU 4G63 MT-AT.pdf", from raw.githubusercontent.com; `pdftotext -layout` works): switch inputs on the turbo ECU are pin 87 throttle idle switch/ACD input, 45 A/C pressure switch 1, 24 A/C load signal (idle up), 37 P/S oil pressure switch, 86 vehicle speed, 56 diag test mode. Pins 71 (neutral/park inhibit) and 91 (ignition inhibit) are "SH4 only" (GTA/Airtrek), not the RVR. The "Auto only connections" block (pins 101-130) is the SH4 ECU's own transmission control; the RVR has a separate transmission computer, so the engine ECU probably does not read shifter switches. Pin 114 "D/C pin 27 TCU" suggests the TCU has its own diagnostic line.
- Gearbox test: a manual has no gear sensor, so the input-word test can only confirm an automatic.

### F20E / limp path
F20E low byte (MUT 0x1E): 0x20 open loop WOT, 0xA0 closed loop, 0x2C decel fuel cut. F1FE bit3 (lambda enable) never set, so the F2D4 limp-table path is not used in normal running.

### RPM and rev limit
F170 = 1,920,000 / crank period (F5CA, the newest of F5CA/CC/CE/D0, shifted from F384 in `knock_fuel_o2_mgmt_8fff`). F17A = (F170+4)>>3 = rpm/31.25 (MUT 21 = F17B); rpm = 7,500,000 / period. The old "F17A is torque, NOT RPM" comments were wrong (corrected). The rev-limit fuel cut is in `fuel_pw_and_airvol_compute` (0x29fba): period < ROM word 0x886 (1000) sets F25A bit5, and (F25A & 0x38) != 0 zeroes the base pulse. That is about 7500 rpm, on a raw single sample with no averaging. F25A bits 0-4 come from F20E (mask 0x89f), so F20E bits 3 and 4 (MUT 1E) also cut fuel. EF6A..EF72 are time counters, not rpm; the `rpm_zone`, `ign_advance` zone, fuel-cut-enable and decel-cut functions are time/start-up gates. No ignition cut found in what was read.

Thresholds near the symptom (rpm byte x 31.25): F3A4 bit8 at 151/160 (4719/5000 rpm, no reader: dead lead), `rpm_load_window` 160 (5000), F224 bit15 at 176 (5500, only gates a small fuel correction), F224 bit11 timer at 192 (6000, EGR/ISC-like, effect unproven), F33E bits at 224 (7000).

### Speed
MUT 0x2F reads F1E9, the low byte of F1E8: a VSS pulse count per 0x11B-tick interval, from F978 (incremented on an ff73 bit0 interrupt). F1EC is a "pulse seen recently" countdown reloaded from ROM value 200 (0xA98); non-zero sets bit 2 of the conditioned input word F0F8 (not logged). Radiator-fan thresholds at ROM 0xE8A-0xE98 are 20/22/35/40 in the same units, so 1 count is about 1 km/h; the old 1.2427 factor was wrong. Row 2F now uses `x` km/h in every profile (mph = x*0.6214); not yet checked against a GPS or speedometer. Speed feeds only the fault flag, the decel cut test, fan/EGR/O2-ready logic and `knock_octane_f0e6_bit3_gate_dispatch`; no path from speed to a fuel or ignition cut was found. F1E4's role is unknown (not renamed).

### Fault flags
`f502_state_table_dispatch` (0x27e9c), table ROM 0x369A, 6 bytes per entry, 21 states. Result 1 clears the current bit (EED6+idx*2); 0 sets the current and stored bit (EEE0+idx*2) unless F09A != 0. MUT 40-44 current (EED7, EED9, EEDB, EEDD, EEDF); MUT 45-49 stored (EEE1, EEE3, EEE5, EEE7, EEE9). Speed fault = state 3: EED8 mask 0x01 (MUT 41 bit0 current, MUT 46 bit0 stored). It needs F1EC == 0, rpm byte > 96 (3000 rpm), load F186 (MUT 1C) > 112, EF78 >= 120, F0F8 bit7, F20E bit1 and F25A bit5 clear. EvoScan's speed-sensor entry has not been matched to this bit. The K-line stored-code read path (SCI1 request, bytes, EED6-EEE8 cluster) is not traced.

F0E6 bit3 -> PCDR bit3 (set = pin low) is set by masked faults in EED6, EED8 & 0xEE (speed fault excluded) and EEDA, or a timer below threshold. MUT 9A bit3. The pin function is unconfirmed; it is not the wastegate pin.

### Boost solenoid
MUT 0x86 = F44D, low byte of F44C, written by `wgdc_output_clamp_f44c` (0x19110) from `wgdc_correction_integrator_update` (0x18fe0) and read by `software_pwm_output_scheduler`. Clamped 0-200 counts (0-100%). It reads 95-100% in every log and 100% on 91 fuel, so it is pegged and does not show the valve state. The integrator compares a load-based boost estimate (F196, source not traced) against a target using tables at 0x2A80 and 0x2A72. The bleed-valve pin is NOT found; candidates are the knock/octane-gated bits in 0x9A (OutRelayBit0 = P1DR.4, OutRelayBit3 = PCDR.3), unconfirmed.

### Boost solenoid switching (added 2026-12-23; supersedes "bleed valve pin NOT found" above)
- From code: `software_pwm_output_scheduler` drives PADR bit1 (PA1) from `F44C` (MUT 86) with no enable flag of its own. This is the boost solenoid output; the physical pin is not yet verified on the board.
- `boost_solenoid_enable_flags_f440_update` (0x18e93): solenoid off when learned octane (MUT 27) is at or below ROM 10DFA (154, 60%), allowed again above 10DFC (192, 75%). Also off when MAF raw high byte exceeds 10DFE (86; Hz unit not determined) until at or below 10E00 (80), or on F1FE bit3 / F200 bit0.
- When off, duty steps down by 0x22 counts every 7 ticks (10DF8) to 0.
- Owner: on 91 fuel boost drops to 0.5 bar after a delay. That matches learned-octane gating. The remembered 100% duty on 91 does not match it (probably read before the value dropped; unconfirmed). Log 86 and 27 together to confirm.
- The F0E6 bit0/bit3 outputs are no longer the candidates for this valve.
- Octane score (MUT 27, 0-255) = knock counter `EEC6`: +1 when knock count < 3, -1 when > 5, else unchanged. It only moves when warm (about 77 C+) and on load (about 90-120+ on the logger scale, by rpm).
- Rate measured in the 2026-11-28 logs: about 1.2 s per step up, 0.6 s down. From switch-off (154) to switch-on (above 192) is 39 steps, about 47 s of qualifying driving; from 0, about 4 min. The owner saw about 200 km before full boost returned; unexplained (mostly light load, or 91 still in the tank).

### TCU
The TCU ROM (`test/rvr/roms/RVR_1998_x3 w4a51 21451005 md352554.hex`, 128 KB) has its own MUT table at Ghidra 0x2FCD0, so the TCU probably answers MUT itself on its own K-line (SCI1 + DTC); SCI3 links it to the engine ECU. Not confirmed. The w4a51 ROM is not loaded in Ghidra; a decompiled `.c` exists. The user's EvoScan transmission profile (`Mitsubishi MUTII TCU.xml`) is in `test/rvr/xml/evoscan/`.

### Earlier corrections (do not repeat the old claims)
IDs 4A and 49 are not switch bytes (4A = F45D ISC duty low byte, 49 = EEE9 diagnostic flag low byte). 0x8A = low byte of the TPS word F13E; 0x8B = low byte of the TCL/torque target F4AC. The RPM channel is valid. The F4AC family is the TCL torque-request loop, not canister purge; outputs go through F0EA bits 2/3 to P1DR.6/P1DR.7 (what those pins connect to is unknown). "Boost is mechanical" and "WGDC is an unused output" were both wrong. Row 38 is not boost (F15F is an unused ADC). Ceddy/Evo comparison: same hardware, different ROM; MUT IDs differ per ROM; port IDs A4-AF (FE82..FE97) are the same on the Evo5 ROM; B0-B3 are Port B mux samples (F0D8-F0DB here, F0DE-F0E1 on Evo5).

## 5. Files and profiles (state as of 2026-11-27d, since committed)
Current EvoScan profiles in `test/rvr/xml/evoscan/`: `_master` (60 rows, verified items only; failing or unproven rows have DataLog="N" with the reason), `_pull_fault` (fast WOT pull rows plus 41, 46, 19, 71), `_pull_fault_knock` (adds 30, 6A-6E), `_faultcheck` (RPM, speed, 40-49 at standstill), `_ports_octane` (ports A4-AF and B0-B3, for the 91 versus high-octane valve test), `_explore` (55 rows incl. TCL watch rows 9B, 70, 8B), and `Mitsubishi MUTII TCU.xml`. The old full/focused/trimmed/pull profiles were removed (copies of full/focused/trimmed remain in `ecu logs/` next to their logs). None of the new profiles has been tried in EvoScan. `test/mut_reqid_logging_reference.xlsx` was corrected. `test/rvr/xml/ecuflash/new/21000011_..._new.corrected.xml` has "POSSIBLY WRONG TCL" comments at 12b0d, 12cc0, 12cd6, 12cec. `test_copy.xml` is kept (34 tables not in the corrected XML). `test/CeddyMod...` and `test/evo5/xml/25570000...xml` stay untracked on purpose.

Ghidra renames done (saved): `engine_torque_pct_scale_calc` -> `engine_rpm_calc_f170_f17a_maybe`; F17A -> `g_nEngineRpmDiv8F17aMaybe`; F1E8 -> `g_nVssPulseCountF1e8`; F1EC -> `g_nVssPulseSeenCountdownF1ec`; F978 -> `g_nVssPulseIsrCountF978`; comments at 0x2184b, 0x27e9c, 0x28038, 0x29fc4, 0x886, 0x21df5 (plus a stray pointer comment at 0x21e30), 0x156f6, and on the F4AC function and `mirror_status_f0ea_to_ports`.

## 6. Open items (todo.md section F has the numbered list)
- Car tests (see section 7): the stutter test and the two-fuel (91 versus high octane) valve test (todo F14, F18).
- Identify which switch each input-word bit is: log Input1/2 Lo/Hi (IDs 00-03) while pressing brake, A/C, shifting P/N/D, headlights, then diff bits; run the bit-flip analysis on all logs (undo the EvoScan scale on the stitched LoadMUT2Byte/RPMMUT2Byte values to get the raw 16 bits). (F3)
- Log the unselected items (0x9B-0xB3, ports 0xA4-0xAF) and a cold start/cranking run (F20E bits 0, 1, 4 never seen). (F4)
- Unexplained: WGDC saturation and WGDCCorr stuck at 255; KnockSum3E, Unk_1B, AirFlowMUT2Byte (r=-0.75 vs load, probably another word; F343/F363 not contiguous); unlogged candidate IDs 0x08/09, 0x0A, 0x2D. (F5) EvoScan formula length limit unknown. (F7)
- Trace F384 (raw crank period capture) and its ISR: filtering, and whether noise can give a period < 1000. Find the F25A/F20E bit3/4 setters. (F13)
- Trace the K-line stored-code read path; match EvoScan's speed-sensor entry to MUT 41/46.
- Find the bleed valve pin. Name F1E4. Study the TCU side (confirm it answers MUT itself).
- Housekeeping: correction notes in `mut_verification_status.md` (IDs 21, 4A, 49, the F4AC family, speed, 0x86); drop dummy-cell rows from any older profiles; add "limp table (F2D4) not used in normal running" to the 11dc9 comment in the corrected XML; fix the stale 2-byte byte-order line in `docs/archive/HANDOFF_2026-11-22.md`.

## 7. Car test plan
1. Log `_faultcheck` at idle before clearing codes. 2. Clear codes. 3. WOT pull 3000-6500 rpm with `_pull_fault`. 4. Read codes immediately. Watch RPM steps, MUT 29 pulse width, 06 timing, 1E bits 3/4, 9A bit3, 41/46 bit0. Ideally add a boost gauge, fuel pressure gauge and wideband. Swap one part at a time: speed sensor, crank angle sensor/distributor, ignition parts, ECU last (same ROM only). Physical checks not visible to the ECU: distributor, plugs, coils, leads, fuel pressure, exhaust restriction.

## 8. Other file in this folder
`injector-pulse-path.md` (2026-11-21) is a separate narrated trace of `fuel_pw_and_airvol_compute` and the pulse units; it is not part of this investigation and stays as is.

## 2026-12-23 log replay against the maps (`replay_logs.py`)

- Logged AFR target matches the High Octane Fuel Map (median 0.03 AFR).
- WOT timing matches High Octane Ignition Map 1 with knock sum 0-2 (median -0.1 deg) and falls further below it as knock sum rises: about -2 (3-5), -3 (6-8), -4.5 (9-11), -5.6 (12-17).
- Where O2 was logged (to about 6000 rpm) it stayed rich; injector duty about 64 %.
- Correction to the note above that 5530 rpm was the highest WOT: the 2026-11-28 logs reach about 6500, with knock sum 8-19 from about 5900. Those logs have no O2 column.
- Unexplained: single-sample injector pulse drops of about 2 ms with steady load, 15 of them, almost all 5000-6500 rpm. Log MAF Hz with pulse width to check.
