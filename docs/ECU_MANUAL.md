# RVR and Evo 4-6 ECU manual

Draft as of 2026-12-23.

## About this manual

This manual records how the factory ECU works, based mainly on disassembly of one Mitsubishi RVR 4G63T manual ROM (21000011, md352553). Do not assume an RVR finding holds on an Evo until it has been checked there.

| Car | What has been checked |
| --- | --- |
| RVR X3 manual, 21000011 | Code, tables and some logging |
| Evo 5 GSR, 22580006 | Table names, and fuel and ignition map values; code not traced |
| Evo 4 | Not checked |
| Evo 6 | Not checked |

Statements carry these labels where it matters:

- **Code**: read from the disassembly.
- **Logged**: also seen in logs or on the car.
- **Inferred**: a reasonable reading that is not proven.

## ROM layout

An XML table address is the ROM file offset plus 0x10000. For example, address 118bb is file offset 0x18bb. (**Code**)

| Table type | Header before the data | Header bytes |
| --- | --- | --- |
| Single axis (EcuFlash “2D”) | 4 bytes | 02, offset, axis cell |
| Two axes (EcuFlash “3D”) | 7 bytes | 03, offset, axis 1 cell, axis 2 cell, row length |

An axis record holds an output cell, an input cell, a point count and the breakpoints. The XML axis address is the record address plus 6. Output cells are reused, so only the code shows which axis feeds a table.

The row length tells you which axis varies fastest. On the main fuel and ignition maps that is RPM. Reading them the other way gives a skewed, nonsense map. (**Code**)

| Quantity | From raw value x |
| --- | --- |
| RPM axis | x × 1000 / 256 |
| Load axis | x × 10 / 32 |
| AFR target | 14.7 × 128 / x |
| Ignition timing | signed byte, degrees |

## Engine speed and load

The ECU gets RPM by timing one edge of the pulse on pin P54: RPM = 7,500,000 / period. (**Code**, **Logged**)

| Value | RAM | MUT ID | Conversion |
| --- | --- | --- | --- |
| RPM | F17B | 21 | x × 31.25 |
| ECU load |  | 1C | x × 5 / 8 |
| Airflow per revolution | F18D | 1D | x × 200 / 255 |
| Airflow sensor frequency |  | 1A | x × 6.25 Hz |

The RVR examined has no MAP sensor. The other edge of the P54 pulse feeds the cylinder cut monitor described below. Whether the pulse comes from the cam or crank sensor is not confirmed.

The ECU works out load from a measured airflow per engine revolution, multiplied by a fixed scaling word (address 10810). Coolant and intake air temperature factors then correct it, where 0x80 means 1.0. (**Code**, run in the emulator)

## Fuel trims

In closed loop the ECU moves the low and mid long-term fuel trim cells a limited step toward each other when a status value (F218) changes. The routine was earlier mistaken for octane code. (**Code**)

## Fuel and ignition maps

At high RPM the RVR fuel targets are close to the Evo 5’s, while RVR timing is mostly more advanced at load 180.

| Map (RVR) | High octane | Low octane |
| --- | --- | --- |
| Fuel map | 118bb | 11ac3 |
| Fuel map 1 | 119bf | 11bc7 |
| Ignition map 1 | 11f7b | 12237 |
| Ignition map 2 | 120d9 | 12395 |

Which of each pair the engine uses under which conditions has not been determined.

High octane values at load 180, RVR 118bb, 11f7b and 120d9 against the stock Evo 5:

| RPM | RVR AFR | Evo 5 AFR | RVR timing map 1 | RVR timing map 2 | Evo 5 timing |
| --- | --- | --- | --- | --- | --- |
| 4000 | 10.5 | 10.3 | 14° | 14° | 13° |
| 5000 | 10.0 | 10.1 | 17° | 16° | 12° |
| 6000 | 9.5 | 9.7 | 19° | 17° | 16° |
| 7000 | 9.5 | 9.4 | 21° | 17° | 19° |

The engines and hardware differ, so the Evo 5 values are a reference, not a target.

Map lookups interpolate between the four surrounding cells, using a fraction from 0 to 255. (**Code**, run in the emulator)

The RVR pull logs of 26 to 28 November 2026 match fuel map 118bb: the logged AFR target is within 0.03 AFR (median). With little knock, logged timing matches ignition map 11f7b. As knock rises, the ECU runs further below the map. (**Logged**)

| Knock sum | Timing against map 11f7b, full throttle |
| --- | --- |
| 0 to 2 | 0.1° below |
| 3 to 5 | 2° below |
| 6 to 8 | 3° below |
| 9 to 11 | 4.5° below |
| 12 to 17 | 5.6° below |

On that car, knock counts start near 5500 RPM and reach 19 in the pulls to about 6500 RPM. Whether this is real detonation or mechanical noise is not known. Where the front O2 sensor was logged, to about 6000 RPM, it stayed rich and injector duty was about 64%.

## Knock and octane

Knock counts move a learned octane level, and a low level switches boost control off.

1. The knock sensor is read on analogue channel 6 (F15C, MUT 30, 0.0195 V per count). (**Code**)
2. The reading is rescaled in three bands to F3A8 (MUT 6A). (**Code**)
3. The ECU keeps a knock sum (MUT 26).
4. A knock sum below 3 raises the octane level (MUT 27) by one step. Above 5 lowers it by one. From 3 to 5 it holds. (**Code**)
5. Boost control needs the octane level above 192 (75%) to enable. It disables at 154 (60%) or below. (**Code**)

| Octane level change | Time |
| --- | --- |
| One step up | about 1.2 s (**Logged**) |
| One step down | about 0.6 s (**Logged**) |
| From boost off (154) to boost on again | 39 steps, about 47 s of qualifying driving |
| From zero to boost on | 193 steps, about 4 min |

Qualifying driving means the load is high enough for octane control (address 12844). It is off up to 2000 RPM, then needs load above 90% at 2500 RPM, rising to 120% from 4000 RPM. So normal driving can take far longer than the times above.

The octane level only moves when all of these hold (**Code**, run in the emulator):

- Coolant is at or above the set minimum (raw 117, about 77 °C).
- Neither the flat knock signal flag nor its related sensor fault flag is set.
- A further internal enable flag (F3A4 bit 6) is set.
- Load is at or above the threshold for the current RPM.

On one RVR run on 91 fuel, boost fell to 0.5 bar after a delay and took about 200 km on 100 octane to return fully. (**Logged**)

The octane level is also read by the ignition and fuel trim blending code. The exact blend has not been traced.

## Cylinder cut monitor

The ECU watches for uneven time between engine pulses and can cut injectors. This reads as misfire protection (**Inferred**); it does not use the knock sensor.

| Part | On RVR 21000011 |
| --- | --- |
| Single cylinder cut | Inactive: tier threshold tables are blank |
| Cylinder pair cut, 1 and 4 or 2 and 3 | Active |

For the pair cut (**Code**):

- It needs 200 qualifying events in a row on one pair.
- New detection runs only from 1500 to 3000 RPM, within a load range.
- The thresholds are at 13142, against load.
- Once tripped, it holds until the engine stops.

The five tables named Knock Sensor Filter Map on the Evo 5 are called Crank Fluctuation Threshold Map 1 to 5 in the RVR XML (12f29, 12f95, 13001, 1306d, 130d9). The Evo 5 code has not been traced, so their use there is unconfirmed.

None of this has been tested on a car, and fault code storage has not been traced.

## Feature switches

These bytes are all zero on RVR 21000011. None has been tested on a car. (**Code**)

| Address | What a non-zero value does |
| --- | --- |
| 102cb | Runs the decel fuel cut gate, which also touches idle target and closed loop logic |
| 102d8 | Runs an extra idle correction (F422) |
| 102d9 | Runs an extra idle flag (F3F0 bit 8) |
| 102e2 | Selects a different idle control path and hardware setup. Do not change it |

## Logging with EvoScan

Fewer logged items means more samples of each, so pick the profile for the job. Profiles are in `test/rvr/xml/evoscan` in the repository.

| Profile name ends | Use |
| --- | --- |
| pull\_knock | Short high RPM knock pull, 11 items |
| pull\_airfuel | Air and fuel during a pull |
| pull\_fault | Knock internals and fault flags |
| faultcheck | Fault codes |
| ports\_octane | ECU port pins and octane |
| master | Full reference list |

The pull\_knock profile logs RPM (21), load (1C), throttle (17), timing (06), knock sum (26), knock voltage (30), processed knock (6A), injector pulse width (29, 0.256 ms per count), front O2 (13), airflow frequency (1A) and octane level (27). It has not yet been run in EvoScan.

Do full load pulls only somewhere safe and legal, with a second person running the laptop.

## Testing code in the emulator

Single functions from the ROM can be run in Ghidra with `ghidra scripts/EmulateFunction.java`, giving it RAM inputs and reading what changed. Timers, sensors and serial ports are not simulated.

On 23 December 2026 the basic maths routines, two axis lookups, two fuel maps, two ignition maps and the octane counter gave the expected results. `test/rvr/replay_logs.py` compares new EvoScan pull logs with the maps.

## Open questions

- [ ] Do Evo 4, 5 and 6 share the knock, octane and cylinder cut logic?
- [ ] How does the Evo 5 code use its Knock Sensor Filter Maps?
- [ ] When does the ECU use fuel and ignition map 1 or map 2?
- [ ] How does the octane level blend the high and low octane maps?
- [ ] Does the cylinder cut monitor store a fault code?
- [ ] Which sensor drives pin P54?
- [ ] Is the knock above 5500 RPM real detonation or engine noise?
- [ ] Why does injector pulse drop by about 2 ms in single log samples, mostly between 5000 and 6500 RPM?

Not yet written up: boost control duty, idle control, closed loop fuelling, rev and boost cuts, and the link to the automatic transmission controller.

## Computed table axes (the shared scratch cell F0BA)

Many tables take their axis input from a scratch cell, F0BA, which the code fills just before the lookup.
Checked in the emulator or read from the code on 2026-12-23.

| Axis | Input | Unit | Checked |
|---|---|---|---|
| Boost error (2d59c) | 4 x (load F196/2 - F44E - 32), limited 0..255 | load % = x*5/32-20 | emulator, 6 cases exact |
| Air density index (2d210) | IAT factor (table 11834) x 205 / barometer F130 | raw | emulator (barometer), code (IAT) |
| TPS + trim (2d404) | TPS + table 12986 | TPS % | emulator (trim zero) |
| Load axes (2d186, 2d308, 2d382, 2d760) | F194 or F196, sometimes with an adder | load % = x*10/32 | emulator (adder zero), code |
| Idle error (2d14c) | engine speed against idle target | rpm = x*125/16 | code |
| O2 heater rpm (2d3ae) | F180/16 | rpm = x*125/16 (inferred) | code |
| Trim (2d200) | long term fuel trim EE98/EE9A | % = x*100/128 | code |

F4EA (axis 2d3c8) is a filtered 0-255 ratio, not throttle position. What it measures is unknown.
F1E8 is vehicle speed (km/h = x*2), not coolant temperature.
Axes 2d1ba, 2d6e0, 2d736, 2d876 and 2d8dc are not referenced by any code in this ROM.

**Boost target.** The error is zero when load equals the Desired Engine Load table value (12ac2/12ad6) plus the Boost Control Load Offset (10e0a, 40). A cell reading 108 therefore means a target of 148. (Emulator)

**Load units.** F190, F194 and F196 are load % = x*5/16. F186, F188 and F18C hold half that value, so load % = x*5/8.

## Timers

The main tick is timer 4: 5000 counts of 0.25 us = **1.25 ms**. Every 4th tick (5 ms) the scheduler steps the timers. Which rate a timer runs at depends on its RAM address. (**Code**; 16 MHz clock from the hardware manual, agreeing with the logged RPM formula. Not measured on the car.)

| RAM address | Step | Direction |
|---|---|---|
| EF64-EF69 | 5 ms | up |
| EF6A-EF73 | 25 ms | up (EF6A = time since start) |
| EF74-EF79 | 500 ms | up |
| EF7A-EF8F | 5 ms | down |
| EF90-F011 | 25 ms | down |
| F012-F04D | 50 ms | down |
| F04E-F065 | 100 ms | down |
| F066-F0B7 | 500 ms | down |

Some ROM delays are multiplied before use (x20 on a 25 ms counter = 0.5 s per count). Timers in F2xx are engine event counts, not time.

## Table headers and XML integrity (2026-12-23)

- An XML table address must be the first **data** byte. The header sits just before it: 4 bytes for a one-axis table (`02 bias cell`), 7 for a two-axis table (`03 bias cellX cellY rowlen`). An address that lands on the header, or inside another table, will corrupt the ROM when edited. (**Code**, checked against both ECU ROMs)
- The lookup routine adds the header bias to every cell before interpolating: 20 on ignition tables, 40 on the two temperature conversion tables. The temperature tables therefore store signed degrees C. (**Code**)
- `After-Start Timing Limit Map` (124f3 when F0F8 bit5 is set, 12651 when clear): limit = low octane ignition map + 20 + shown value. The timing is blended towards this limit after a start and is never raised by it. (**Code**, not tested on the car)
