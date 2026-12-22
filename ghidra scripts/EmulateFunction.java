// Run one H8/539F function in Ghidra's P-code emulator and report what it changed.
// Script Manager: you are prompted. With arguments: <function name or hex address> [addr=hex ...]
// e.g.  fueling_inj_pw_calc f1b6=0200 f29a=0080 f298=0080
// The number of hex digits sets the size: 2 = byte, 4 = word. RAM EE00-FFFF starts as zero.
// Timers, ADC, serial and interrupts are NOT simulated; functions that wait on them hit the step limit.
//@category H8539F
import ghidra.app.script.GhidraScript;
import ghidra.app.emulator.EmulatorHelper;
import ghidra.pcode.emulate.BreakCallBack;
import ghidra.pcode.memstate.MemoryState;
import ghidra.pcode.pcoderaw.PcodeOpRaw;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.symbol.Symbol;

public class EmulateFunction extends GhidraScript {
    private static final long RAM = 0xee00, RAM_LEN = 0x1200, STACK = 0xfe00;
    private static final int MAX_STEPS = 100000;

    @Override
    public void run() throws Exception {
        String[] args = getScriptArgs();
        if (args.length == 0)
            args = askString("Emulate", "function [addr=hex ...]").trim().split("\\s+");
        Function f = null;
        for (Function g : currentProgram.getFunctionManager().getFunctions(true))
            if (g.getName().equals(args[0])) f = g;
        if (f == null) f = getFunctionContaining(toAddr(Long.parseLong(args[0].replace("0x", ""), 16)));
        if (f == null) { printerr("No function " + args[0]); return; }

        final EmulatorHelper e = new EmulatorHelper(currentProgram);
        try {
            // The core's segment userop (page register : offset) has no built-in behaviour.
            e.registerCallOtherCallback("spSegment", new BreakCallBack() {
                @Override
                public boolean pcodeCallback(PcodeOpRaw op) {
                    MemoryState m = e.getEmulator().getMemState();
                    long page = m.getValue(op.getInput(1)) & 0xff;
                    long off = m.getValue(op.getInput(2)) & 0xffff;
                    m.setValue(op.getOutput(), (page << 16) | off);
                    return true;
                }
            });
            long entry = f.getEntryPoint().getOffset();
            e.writeRegister("PC", entry);
            e.writeRegister("CP", entry >> 16);
            e.writeRegister("SP", STACK);
            for (String r : new String[] {"DP", "EP", "TP", "BR"}) e.writeRegister(r, 0);
            e.writeMemory(toAddr(RAM), new byte[(int) RAM_LEN]);
            for (int i = 1; i < args.length; i++) {
                String[] p = args[i].split("=");
                String hex = p[1].replace("0x", "");
                long v = Long.parseLong(hex, 16);
                byte[] b = new byte[(hex.length() + 1) / 2];
                for (int k = b.length - 1; k >= 0; k--, v >>= 8) b[k] = (byte) v;
                e.writeMemory(toAddr(Long.parseLong(p[0].replace("0x", ""), 16)), b);
            }
            byte[] before = e.readMemory(toAddr(RAM), (int) RAM_LEN);

            int steps = 0;
            String why = "step limit (probably waiting on hardware)";
            while (steps < MAX_STEPS && !monitor.isCancelled()) {
                Address a = e.getExecutionAddress();
                Instruction ins = getInstructionAt(a);
                if (ins == null) { why = "reached " + a + ", which is not an instruction"; break; }
                // A return with the stack back where it started is the end of this function.
                if (ins.getFlowType().isTerminal() && e.readRegister("SP").longValue() == STACK) { why = "returned"; break; }
                if (!e.step(monitor)) { why = "halted at " + a + " " + ins + ": " + e.getLastError(); break; }
                steps++;
            }
            println(f.getName() + " @ " + f.getEntryPoint() + ": " + why + " after " + steps + " steps");
            StringBuilder regs = new StringBuilder("registers:");
            for (String r : new String[] {"R0", "R1", "R2", "R3", "R4", "R5"})
                regs.append(String.format(" %s=%04x", r, e.readRegister(r).intValue() & 0xffff));
            println(regs.toString());
            byte[] after = e.readMemory(toAddr(RAM), (int) RAM_LEN);
            println("RAM changed (stack excluded):");
            for (int i = 0; i < RAM_LEN; i++) {
                long addr = RAM + i;
                if (before[i] == after[i] || (addr > STACK - 0x100 && addr <= STACK + 1)) continue;
                Symbol s = getSymbolAt(toAddr(addr));
                println(String.format("  %04x %02x -> %02x %s", addr, before[i] & 0xff, after[i] & 0xff, s == null ? "" : s.getName()));
            }
        } finally {
            e.dispose();
        }
    }
}
