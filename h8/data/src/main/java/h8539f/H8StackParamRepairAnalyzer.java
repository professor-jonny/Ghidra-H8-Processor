package h8539f;

import ghidra.app.services.AbstractAnalyzer;
import ghidra.app.services.AnalysisPriority;
import ghidra.app.services.AnalyzerType;
import ghidra.app.util.importer.MessageLog;
import ghidra.framework.options.Options;
import ghidra.program.model.address.AddressSetView;
import ghidra.program.model.data.DataType;
import ghidra.program.model.data.UnsignedCharDataType;
import ghidra.program.model.data.UnsignedShortDataType;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.Instruction;
import ghidra.program.model.listing.Parameter;
import ghidra.program.model.listing.ParameterImpl;
import ghidra.program.model.listing.Program;
import ghidra.program.model.listing.Variable;
import ghidra.program.model.listing.VariableStorage;
import ghidra.program.model.scalar.Scalar;
import ghidra.program.model.symbol.RefType;
import ghidra.program.model.symbol.SourceType;
import ghidra.util.exception.CancelledException;
import ghidra.util.task.TaskMonitor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Checks the stack parameters of hand-defined (USER_DEFINED) signatures against what the
 * function's own LINK/UNLK frame actually reads, and optionally repairs them.
 *
 * H8FramePointerParamAnalyzer derives parameters for functions that have no hand-set signature
 * and deliberately skips USER_DEFINED ones. This analyzer covers those: it never changes names,
 * types or the calling convention, and only moves/adds stack storage.
 *
 * Evidence: every @(N:8,FP) operand with N &gt; 0 inside a link/unlk function, whose first access
 * is a read. FP = entry SP - 2, so the Ghidra stack offset is N - 2. A byte access at an odd N
 * is the low byte of the word slot that starts at N - 1 (big endian).
 *
 * Layout model: arguments are pushed as 2-byte slots starting at stack offset 4; a parameter
 * takes ceil(size/2) slots, and a 1-byte parameter sits in the low byte of its slot.
 *
 * Actions, per function:
 *  - every observed access already inside a declared parameter: nothing to do
 *  - re-packing the declared parameters (in order) covers every access: misplaced, repaired
 *  - accesses remain beyond the last declared parameter: reported, optionally added
 *  - anything else: reported only
 */
public class H8StackParamRepairAnalyzer extends AbstractAnalyzer {

    private static final String ANALYZER_NAME = "H8 Stack Parameter Repair Analyzer";
    private static final String DESCRIPTION =
        "Checks stack parameters of hand-defined H8 signatures against the function's own "
        + "LINK-frame reads; repairs misplaced storage and optionally adds missing parameters.";

    private static final String OPTION_DRY_RUN = "Dry run (report only, change nothing)";
    private static final String OPTION_REPAIR = "Repair misplaced parameters";
    private static final String OPTION_ADD = "Add missing trailing parameters";

    private boolean dryRun = true;
    private boolean repair = true;
    private boolean addMissing = true;

    public H8StackParamRepairAnalyzer() {
        super(ANALYZER_NAME, DESCRIPTION, AnalyzerType.FUNCTION_ANALYZER);
        setPriority(AnalysisPriority.FUNCTION_ANALYSIS.after().after().after());
        setDefaultEnablement(false);
        setSupportsOneTimeAnalysis();
    }

    @Override
    public boolean canAnalyze(Program program) {
        return program.getLanguage().getLanguageID().toString().toUpperCase().contains("H8539F");
    }

    @Override
    public void registerOptions(Options options, Program program) {
        options.registerOption(OPTION_DRY_RUN, Boolean.valueOf(dryRun), null,
            "Only log what would change. Turn off to apply repairs.");
        options.registerOption(OPTION_REPAIR, Boolean.valueOf(repair), null,
            "Move declared stack parameters to the offsets the code actually reads.");
        options.registerOption(OPTION_ADD, Boolean.valueOf(addMissing), null,
            "Append parameters for stack slots read beyond the last declared parameter.");
    }

    @Override
    public void optionsChanged(Options options, Program program) {
        dryRun = options.getBoolean(OPTION_DRY_RUN, dryRun);
        repair = options.getBoolean(OPTION_REPAIR, repair);
        addMissing = options.getBoolean(OPTION_ADD, addMissing);
    }

    /** Summary counts of the last run, for scripts and tests. */
    public int checked, ok, repaired, added, reported;

    @Override
    public boolean added(Program program, AddressSetView set, TaskMonitor monitor, MessageLog log)
            throws CancelledException {
        checked = ok = repaired = added = reported = 0;
        java.util.Iterator<Function> it = program.getFunctionManager().getFunctionsOverlapping(set);
        while (it.hasNext()) {
            monitor.checkCancelled();
            Function f = it.next();
            if (f.getSignatureSource() != SourceType.USER_DEFINED) {
                continue;
            }
            Map<Integer, Integer> obs = observe(program, f, monitor); // stack offset -> size
            if (obs == null || obs.isEmpty()) {
                continue;
            }
            checked++;
            try {
                process(program, f, obs, log);
            } catch (Exception e) {
                reported++;
                log.appendMsg(ANALYZER_NAME, f.getName() + " at " + f.getEntryPoint() + ": " + e);
            }
        }
        return true;
    }

    private void process(Program program, Function f, Map<Integer, Integer> obs, MessageLog log)
            throws Exception {
        List<Parameter> declared = new ArrayList<>();
        List<Parameter> inRegisters = new ArrayList<>();
        for (Parameter p : f.getParameters()) {
            if (p.isStackVariable()) {
                declared.add(p);
            } else {
                inRegisters.add(p);
            }
        }
        declared.sort((a, b) -> Integer.compare(a.getStackOffset(), b.getStackOffset()));

        if (covered(obs, declared)) {
            ok++;
            return;
        }
        if (!inRegisters.isEmpty()) {
            // A declared parameter that the calling convention put in a register, while the
            // code reads the stack: the declared storage is probably wrong, but which
            // parameter belongs in which slot is not something to guess. Report only.
            reported++;
            StringBuilder sb = new StringBuilder();
            for (Parameter p : inRegisters) {
                sb.append(p.getName()).append('=').append(p.getVariableStorage()).append(' ');
            }
            log.appendMsg(ANALYZER_NAME, f.getName() + " at " + f.getEntryPoint()
                + ": code reads stack offsets " + obs.keySet() + " but declared parameter(s) "
                + sb + "are bound to registers; fix the storage by hand");
            return;
        }

        // Re-pack the declared stack parameters from offset 4.
        int cursor = 4;
        List<int[]> layout = new ArrayList<>(); // {offset, size}
        for (Parameter p : declared) {
            int len = p.getLength();
            int slots = Math.max(1, (len + 1) / 2);
            int off = (len == 1) ? cursor + 1 : cursor;
            layout.add(new int[] {off, len});
            cursor += slots * 2;
        }
        Map<Integer, Integer> unmatched = new TreeMap<>();
        for (Map.Entry<Integer, Integer> e : obs.entrySet()) {
            if (!insideLayout(e.getKey(), layout)) {
                unmatched.put(e.getKey(), e.getValue());
            }
        }

        boolean layoutDiffers = false;
        for (int i = 0; i < declared.size(); i++) {
            if (declared.get(i).getStackOffset() != layout.get(i)[0]) {
                layoutDiffers = true;
            }
        }

        List<Variable> newParams = new ArrayList<>();
        boolean changed = false;
        String what = "";

        if (unmatched.isEmpty() && layoutDiffers) {
            if (!repair) {
                reported++;
                log.appendMsg(ANALYZER_NAME, f.getName() + " at " + f.getEntryPoint()
                    + ": declared stack offsets " + describe(declared)
                    + " do not match accesses " + obs.keySet() + " (repair is off)");
                return;
            }
            for (int i = 0; i < declared.size(); i++) {
                Parameter p = declared.get(i);
                newParams.add(new ParameterImpl(p.getName(), p.getDataType(),
                    new VariableStorage(program, layout.get(i)[0], p.getLength()), program,
                    SourceType.USER_DEFINED));
            }
            changed = true;
            what = "moved stack parameters " + describe(declared) + " -> " + describeLayout(layout);
        }
        else if (!unmatched.isEmpty()) {
            // Only extend when the extra accesses continue straight after the last parameter.
            boolean contiguous = true;
            int next = cursor;
            List<int[]> extra = new ArrayList<>();
            for (Map.Entry<Integer, Integer> e : unmatched.entrySet()) {
                int off = e.getKey();
                int size = e.getValue();
                int slotStart = (size == 1) ? off - 1 : off;
                if (slotStart != next) {
                    contiguous = false;
                    break;
                }
                extra.add(new int[] {off, size});
                next += 2;
            }
            if (!addMissing || !contiguous || (layoutDiffers && !repair)) {
                reported++;
                log.appendMsg(ANALYZER_NAME, f.getName() + " at " + f.getEntryPoint()
                    + ": accesses at " + unmatched + " fall outside declared " + describe(declared)
                    + (contiguous ? " (adding is off)" : " and are not a simple continuation"));
                return;
            }
            for (int i = 0; i < declared.size(); i++) {
                Parameter p = declared.get(i);
                newParams.add(new ParameterImpl(p.getName(), p.getDataType(),
                    new VariableStorage(program, layout.get(i)[0], p.getLength()), program,
                    SourceType.USER_DEFINED));
            }
            int n = declared.size();
            for (int[] x : extra) {
                DataType dt = x[1] == 1 ? new UnsignedCharDataType() : new UnsignedShortDataType();
                newParams.add(new ParameterImpl("param_" + (++n), dt,
                    new VariableStorage(program, x[0], x[1]), program, SourceType.ANALYSIS));
            }
            changed = true;
            what = (layoutDiffers ? "moved " + describe(declared) + " -> " + describeLayout(layout)
                + " and " : "") + "added " + extra.size() + " parameter(s) at "
                + unmatched.keySet();
        }
        else {
            reported++;
            return;
        }

        if (!changed) {
            return;
        }
        if (dryRun) {
            reported++;
            log.appendMsg(ANALYZER_NAME, "[dry run] " + f.getName() + " at " + f.getEntryPoint()
                + ": would have " + what);
            return;
        }
        // keep any register parameters that were declared
        List<Variable> all = new ArrayList<>();
        for (Parameter p : f.getParameters()) {
            if (!p.isStackVariable()) {
                all.add(p);
            }
        }
        all.addAll(newParams);
        f.updateFunction(f.getCallingConventionName(), f.getReturn(), all,
            Function.FunctionUpdateType.CUSTOM_STORAGE, true, SourceType.USER_DEFINED);
        if (what.startsWith("added") || what.contains(" and added")) {
            added++;
        }
        if (what.startsWith("moved")) {
            repaired++;
        }
        log.appendMsg(ANALYZER_NAME, f.getName() + " at " + f.getEntryPoint() + ": " + what);
    }

    private static boolean covered(Map<Integer, Integer> obs, List<Parameter> declared) {
        for (Map.Entry<Integer, Integer> e : obs.entrySet()) {
            boolean in = false;
            for (Parameter p : declared) {
                int o = p.getStackOffset();
                if (e.getKey() >= o && e.getKey() < o + p.getLength()) {
                    in = true;
                }
            }
            if (!in) {
                return false;
            }
        }
        return true;
    }

    private static boolean insideLayout(int off, List<int[]> layout) {
        for (int[] l : layout) {
            if (off >= l[0] && off < l[0] + l[1]) {
                return true;
            }
        }
        return false;
    }

    private static String describe(List<Parameter> ps) {
        StringBuilder sb = new StringBuilder("[");
        for (Parameter p : ps) {
            sb.append(p.getName()).append('@').append(p.getStackOffset()).append('+')
                .append(p.getLength()).append(' ');
        }
        return sb.append(']').toString();
    }

    private static String describeLayout(List<int[]> l) {
        StringBuilder sb = new StringBuilder("[");
        for (int[] x : l) {
            sb.append('@').append(x[0]).append('+').append(x[1]).append(' ');
        }
        return sb.append(']').toString();
    }

    /**
     * Stack offset -> access size for every positive FP-relative read of a link/unlk function.
     * Returns null when the function has no complete LINK frame.
     */
    private Map<Integer, Integer> observe(Program program, Function f, TaskMonitor monitor)
            throws CancelledException {
        boolean sawLink = false;
        boolean sawUnlk = false;
        Map<Integer, Integer> sizes = new TreeMap<>();
        Map<Integer, Boolean> firstRead = new HashMap<>();
        for (Instruction insn : program.getListing().getInstructions(f.getBody(), true)) {
            monitor.checkCancelled();
            String m = insn.getMnemonicString();
            if ("link".equalsIgnoreCase(m)) {
                sawLink = true;
                continue;
            }
            if ("unlk".equalsIgnoreCase(m)) {
                sawUnlk = true;
                continue;
            }
            if (!sawLink) {
                continue;
            }
            for (int op = 0; op < insn.getNumOperands(); op++) {
                String repr = insn.getDefaultOperandRepresentation(op);
                if (repr == null || !repr.toUpperCase().contains(",FP)")) {
                    continue;
                }
                Integer n = null;
                for (Object o : insn.getOpObjects(op)) {
                    if (o instanceof Scalar) {
                        n = (int) ((Scalar) o).getValue();
                        break;
                    }
                }
                if (n == null) {
                    int a = repr.indexOf('(');
                    int c = repr.indexOf(':', a);
                    if (a >= 0 && c > a) {
                        try {
                            String h = repr.substring(a + 1, c).trim();
                            boolean neg = h.startsWith("-");
                            int v = Integer.parseInt(h.replace("-", "").replaceAll("^0[xX]", ""), 16);
                            n = neg ? -v : v;
                        } catch (NumberFormatException e) {
                            n = null;
                        }
                    }
                }
                if (n == null || n <= 0) {
                    continue;
                }
                int size = m.toLowerCase().endsWith(".b") || m.toLowerCase().contains(".b")
                    && !m.toLowerCase().contains(".w") ? 1 : 2;
                int off = n - 2;
                if (!firstRead.containsKey(off)) {
                    RefType rt = insn.getOperandRefType(op);
                    firstRead.put(off, rt != null && rt.isRead());
                }
                Integer old = sizes.get(off);
                if (old == null || size > old) {
                    sizes.put(off, size);
                }
            }
        }
        if (!sawLink || !sawUnlk) {
            return null;
        }
        Map<Integer, Integer> out = new TreeMap<>();
        for (Map.Entry<Integer, Integer> e : sizes.entrySet()) {
            if (Boolean.TRUE.equals(firstRead.get(e.getKey()))) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }
}
