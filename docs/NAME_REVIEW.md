# Name review (2026-12-22)

**Applied in Ghidra (program `.hex.5_readable`):** section 1 placeholder `MUT_xx` labels renamed with the tidied names below where they differ from "Proposed" (isc_correction_default/alt_mode, vss_speed_count, intake_air_temp, throttle_transient_detector, boost_solenoid_duty, dead_*), 47 renamed and 2 created. `g_rpm_zone_dwell_counter_ef6a` -> `g_time_counter_ef6a`; `degen_tcu_shift_solenoid_*` -> `degen_tcu_table_*`. **Section 2 applied after reading the code:** `rpm_map_zone_flags_f43e_update` -> `temp_zone_flags_f43e_update` (sets F43E bits 8/9 from F118 and F10E vs calibration constants), `rpm_zone_enable_check` -> `start_time_window_check` (EF6A time counter vs a temperature-zone threshold x 0x14), `ign_advance_rpm_zone_enable_check` -> `ign_advance_time_load_gate_check` (same delay plus F186 vs table 0x12aea), `f0ea_bit7_rpm_zone_update` -> `f0ea_bit7_start_window_update`, `g_rpm_zone_flags_f43e` -> `g_temp_zone_start_flags_f43e`, `hdr_map_tps_axis` -> `hdr_coolant_temp_axis_f10e` (axis input F10E, used by coolant_temp_sensor_update). `wgdc_*` kept: boost-error axis and boost error-correction tables support the name; MUT 8B is a separate item. **Section 3 (TCU), corrected:** the XML (note near the "TCU Link (AT only)" tables) records that ROM 21000011 is a universal AT/MT image: on AT cars the ECU and a separate TCU are linked by serial (SCI3) and the ECU side holds the link tables; they are dormant on the manual car but real. So the `tcu_*` prefix is largely right. An earlier pass here wrongly renamed the link sync code to `timer2_event_*`; it is now `tcu_link_sync_state_machine` (0x29cc7: shifts port FE87 bit 1 into F5E6, uses the F5E8 phase and the Sync Pattern / Phase Mask tables at 13284-13296, arms timer channels, then chains into fuel_pw_and_airvol_compute and tcu_periodic_dispatch), `tcu_link_timer_arm` and `tcu_link_timer_reset`. `scaled_time_offset_f382_calc` and `periodic_counters_f5ea_f5f2_update` keep neutral names. ROM config bytes 0x102FD, 0x10300, 0x10301, 0x10310, 0x10314, 0x10316 are 0 here and gate the AT-only parts. **F5E8 (code read 2026-12-22):** not a gear. knock_fuel_o2_mgmt_8fff (0x2902c) increments it 0..3 while F5EE bit0 (link OK) is set and sets it to 1 otherwise; it XORs the F5E6 shift register (port FE87 bit 1) with a pattern at 0x3284+F5E8*2; o2_wideband_cell_offset_adjust compares it with a nibble of F5B8; the ignition sum adds byte [0x287A+F5E8] (low rpm) or [0x287E+F5E8] (F17A above 0xBC6). Labelled `tcu_link_phase_slot_f5e8` (was var_f5e8). Per-gear tables 328E/3296 are indexed by F5E6&3 (the received 2-bit value). The learned per-slot factors in tcu_gear_ratio_calc are indexed by this slot counter, so they may be link timing rather than a gear ratio (unproven, not renamed). **Gear and shift names (final, per owner):** the engine is a 4-cylinder and the car variant has a 4-speed auto. So F5E8 (0-3) is the gear index, and the six samples F714-F71E with masks 1,2,4,8,0x10,0x20 are the six shifts of a 4-speed (1-2, 2-3, 3-4, 4-3, 3-2, 2-1; even/odd groups = up/down). Earlier "cylinder" and "period/speed delta" renames were wrong and are reverted: `tcu_gear_ratio_calc` (per-gear learned factor, +/-1.9%, clamped; spread check F61A), `tcu_shift_ratio_buffer_update` (cam-period delta, per-gear correction table 0x32B8), `tcu_shift_quality_index_calc`, `tcu_shift_pattern_threshold_select`, `tcu_torque_converter_slip_calc`, `tcu_lockup_clutch_state_update` keep their original names; XML "Slip Threshold Tier N" tables and degenerate 13212 are back as before. What each calculates (shift timing vs rpm/speed, slip, quality) is still open. **Still `tcu_*` and unread:** tcu_gear_ratio_calc, tcu_lockup_clutch_state_update, tcu_torque_converter_slip_calc, tcu_solenoid_diagnostic_calc, tcu_shift_ratio_buffer_update, tcu_shift_buffer_average_calc, tcu_shift_quality_index_calc, tcu_shift_pattern_threshold_select, tcu_shift_solenoid_table_init, tcu_sensor_range_check_and_f04e_max_update and the init/reset helpers; check each against the config bytes before trusting the names.

Source: `test/rvr/mut_reqid_logging_reference.xlsx` (sheet "MUT Log Reference"), matched by RAM address to the Ghidra label. Only rows with TRACED / CONFIRMED / REFUTED / DEAD evidence are listed; BLANK, UNTRACED and OPEN rows are left alone. `*` = row was updated by the 2026-11-26/27 logs (strongest evidence). Proposed names are mechanical (spreadsheet name + address) and need your sign-off before applying.

## 1. Placeholder `MUT_xx` labels with evidence

| ReqID | RAM | Ghidra label now | Spreadsheet name | Evidence | Proposed |
|---|---|---|---|---|---|
| 00 | F0F7 | MUT_00 | Input status word 1, low byte (F0F6 word) | TRACED (ROM) * | input_status_word_1_f0f7 |
| 01 | F0F6 | input_status_word_f0f6 | Input status word 1, high byte (F0F6 word) | TRACED (ROM) * | input_status_word_1_f0f6 |
| 02 | F0FD | MUT_02 | Input status word 2, low byte (F0FC word) | TRACED (ROM) * | input_status_word_2_f0fd |
| 08 | EECA | MUT_08 | ISC Correction (mode-shadow, default mode) | CONFIRMED | isc_correction_eeca |
| 09 | F3FB | MUT_09 | ISC Correction low byte (mode-shadow, default mode) | CONFIRMED | isc_correction_low_byte_f3fb |
| 0A | EECC | MUT_0A | ISC Correction (mode-shadow, alt mode) | CONFIRMED | isc_correction_eecc |
| 0B | F3FD | MUT_0B | ISC Correction low byte (mode-shadow, alt mode) | CONFIRMED | isc_correction_low_byte_f3fd |
| 13 | F11F | MUT_13 | Oxygen Sensor | CONFIRMED | oxygen_sensor_f11f |
| 14 | F13B | MUT_14 | Battery Voltage | CONFIRMED | battery_voltage_f13b |
| 16 | EED5 | MUT_16 | ISC Steps | CONFIRMED | isc_steps_eed5 |
| 17 | F13D | MUT_17 | Throttle Position (TPS) | CONFIRMED | throttle_position_f13d |
| 1E | F20F | MUT_1E | Engine mode flags F20E low byte | CONFIRMED * | engine_mode_flags_f20e_low_byte_f20f |
| 21 | F17B | MUT_21 | Engine RPM (x*31.25 rpm) | CONFIRMED * | engine_rpm_f17b |
| 24 | F401 | MUT_24 | Target Idle RPM | CONFIRMED | target_idle_rpm_f401 |
| 26 | F3A3 | MUT_26 | Knock Sum | CONFIRMED | knock_sum_f3a3 |
| 27 | EEC9 | MUT_27 | Octane Level (OctaneFlag) | CONFIRMED | octane_level_eec9 |
| 29 | F970 | - | Injector Pulse Width | CONFIRMED | injector_pulse_width_f970 |
| 2A | F971 | MUT_2A | Injector Pulse Width low byte (same word as 0x29) | CONFIRMED | injector_pulse_width_low_byte_f971 |
| 2B | F972 | - | Air Volume high byte (same word as 0x2C) | CONFIRMED | air_volume_high_byte_f972 |
| 2C | F973 | MUT_2C | Air Volume | CONFIRMED | air_volume_f973 |
| 2F | F1E9 | MUT_2F | Speed (VSS pulse count per interval, about 1 km/h per count) | TRACED (ROM) * | speed_f1e9 |
| 30 | F15D | MUT_30 | Knock Voltage | TRACED (ROM) * | knock_voltage_f15d |
| 38 | F15F | MUT_38 | Unused ADC channel 0xB (F15F), NOT boost | REFUTED * | unused_adc_channel_0xb_f15f |
| 39 | F161 | MUT_39 | ADC channel #8 (physical sensor unidentified) | CONFIRMED (addr+writer) | adc_channel_8_f161 |
| 3A | F117 | MUT_3A | Air (Intake) Temperature | CONFIRMED | air_f117 |
| 3B | F15B | MUT_3B | -- (structurally dead, always reads 0) | CONFIRMED DEAD |  |
| 3C | F123 | MUT_3C_dtc_efi_byte1 | Oxygen Sensor #2 | CONFIRMED | oxygen_sensor_2_f123 |
| 40 | EED7 | MUT_40 | Fault flags current word 0 (EED6 word, low byte) | TRACED (ROM) * | fault_flags_current_word_0_eed7 |
| 41 | EED9 | MUT_41 | Fault flags current word 1 (EED8 word, low byte) | TRACED (ROM) * | fault_flags_current_word_1_eed9 |
| 42 | EEDB | MUT_42 | Fault flags current word 2 (EEDA word, low byte) | TRACED (ROM) * | fault_flags_current_word_2_eedb |
| 43 | EEDD | MUT_43 | Fault flags current word 3 (EEDC word, low byte) | TRACED (ROM) * | fault_flags_current_word_3_eedd |
| 44 | EEDF | MUT_44 | Fault flags current word 4 (EEDE word, low byte) | TRACED (ROM) * | fault_flags_current_word_4_eedf |
| 45 | EEE1 | MUT_45 | Fault flags STORED word 0 (EEE0 word, low byte) | TRACED (ROM) * | fault_flags_stored_word_0_eee1 |
| 46 | EEE3 | MUT_46 | Fault flags STORED word 1 (EEE2 word, low byte) | TRACED (ROM) * | fault_flags_stored_word_1_eee3 |
| 47 | EEE5 | MUT_47 | Fault flags STORED word 2 (EEE4 word, low byte) | TRACED (ROM) * | fault_flags_stored_word_2_eee5 |
| 48 | EEE7 | MUT_48 | Fault flags STORED word 3 (EEE6 word, low byte) | TRACED (ROM) * | fault_flags_stored_word_3_eee7 |
| 49 | EEE9 | MUT_49 | Fault flags STORED word 4 (EEE8 word, low byte) | TRACED (ROM) * | fault_flags_stored_word_4_eee9 |
| 4A | F45D | MUT_4A | ISC duty low byte (F45D) | TRACED (ROM) * | isc_duty_low_byte_f45d |
| 6A | F3A9 | MUT_6A | knock_adc_processed | TRACED (ROM) * | knock_adc_processed_f3a9 |
| 6B | F967 | MUT_6B | knock_base (previous cycle's retard output snapshot) | TRACED (ROM) * | knock_base_f967 |
| 6C | F963 | MUT_6C | knock_var (derived decision magnitude, not raw variance) | TRACED (ROM) * | knock_var_f963 |
| 6D | F969 | MUT_6D | knock_change (delta current/previous) | TRACED (ROM) * | knock_change_f969 |
| 6E | F3B7 | MUT_6E | knock_dynamics (persistence counter) | TRACED (ROM) * | knock_dynamics_f3b7 |
| 6F | EFC3 | MUT_6F | knock_flag -- REFUTED, actually throttle-transient detector | REFUTED | knock_flag_efc3 |
| 83 | F0BB | MUT_83 | -- | CONFIRMED DEAD |  |
| 86 | F44D | MUT_86 | Wastegate Duty Cycle (WGDC) | CONFIRMED * | wastegate_duty_cycle_f44d |
| 8A | F13F | tps_f13e_lowbyte_MUT_8A | TPS word F13E low byte | TRACED (ROM) * | tps_word_f13e_low_byte_f13f |
| 8B | F4AD | MUT_8B | TCL torque target F4AC low byte | TRACED (ROM) * | tcl_torque_target_f4ac_low_byte_f4ad |
| 9A | F0E7 | MUT_9A | Output relay flags F0E6 low byte | TRACED (ROM) * | output_relay_flags_f0e6_low_byte_f0e7 |

## 2. Names the verified notes contradict (still in the program)

- `g_rpm_zone_dwell_counter_ef6a`, `rpm_zone_enable_check`, `ign_advance_rpm_zone_enable_check`, `f0ea_bit7_rpm_zone_update`, `g_rpm_zone_flags_f43e`: EF6A..EF72 are time counters, so these are time gates, not rpm zones.
- `rpm_map_zone_flags_f43e_update`, `hdr_map_tps_axis`: the car has no MAP sensor; check what input the axis reads.
- `wgdc_correction_integrator_update`, `wgdc_output_clamp_f44c`: MUT 8B is not WGDC correction; check whether these two drive the boost solenoid.
- `MUT_6F` (efc3): spreadsheet says REFUTED as knock flag, it is a throttle-transient detector.
- `MUT_86` (f44d): reads 95-100% in every log (pegged); keep the address but do not call it a verified WGDC reading.

## 3. TCU group (about 32 `tcu_*` functions)

There is a separate TCU on this car, so most of this is probably an integrated transmission program in the shared firmware that is idle here. Only the link to the external TCU is real:
- Link: `sci3_rx_process_tcu_byte` (0x2a8d3), `tcl_torque_target_calc_f4ac_maybe` (0x19560), `tcu_link_confirmed_flag_f226_bit7_update` (0x22225), `tcl_*` cells F4A2-F4AC.
- Integrated transmission program (probably idle): `tcu_shift_timing_state_machine`, `tcu_gear_ratio_calc`, `tcu_lockup_clutch_state_update`, `tcu_torque_converter_slip_calc`, `tcu_solenoid_diagnostic_calc`, `tcu_shift_solenoid_table_init` and related.
- `degen_tcu_shift_solenoid_*` labels were named from the function name only; rename to `degen_tcu_*` after confirming.
