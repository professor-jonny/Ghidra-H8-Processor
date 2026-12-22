// H8/539F table use report and axis pairing.
// @category MitsubishiECU
//
// Read-only by default. Finds every call to the table/axis lookup helpers, resolves the pushed
// bank/offset literals to a flat address (bank*0x10000 + offset), decodes the table headers,
// axis records and selector arrays at those addresses, and pairs each table with its axis
// record(s) in two ways:
//   1. cell identity: the table header's RAM cell(s) versus the out cell of each axis record
//   2. control flow: walking backwards from each table call to the axis call that wrote the cell
// Output: a text report next to the user's scripts folder (path printed at the end).
//
// Set APPLY = true to also (inside one transaction, undo-able with Edit > Undo):
//   - type valid headers that are still undefined as byte[4] (one input) or byte[7] (two inputs),
//     the same shape h8539_import_tables_xml2.py uses
//   - add a bookmark in category "H8539F-TABLE-AXIS-FLOW" on each header whose axis record(s) were
//     found by control flow (UNIQUE), naming the record address(es)
//   - tag header-only micro-records (a "table" whose body is the next table header) with a
//     "H8539F-TABLE-DEGENERATE" bookmark and remove any AXIS-FLOW bookmark from them. These are
//     reported as MICRO-RECORD, are not counted as valid tables and are never typed or paired.
// It never renames, never deletes and never touches existing data.
//
// Helper addresses are the RVR 21000011 / 21000012 ones. For another ROM change HELPERS below.
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.*;
import ghidra.program.model.data.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.mem.*;
import ghidra.program.model.symbol.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

public class H8TableUseReport extends GhidraScript {
    static final boolean APPLY = false;
    // name, entry address: interp table, axis, indexed (selector array), read_indexed (selector array), 3-axis
    static final String[] NAMES = { "table_lookup_interp", "axis_lookup_interp", "table_lookup_indexed", "table_read_indexed", "table_3axis_interp_triple" };
    // Defaults are the RVR 21000011 addresses; run() replaces each one with the function of the same name when the program has it (e.g. the w4a51 TCU ROM). 0 = helper not present.
    long[] HELPERS = { 0x14656, 0x14735, 0x14854, 0x14880, 0x148a2 };
    static final int RAM_LO = 0xE000;

    Program p; Memory mem; Listing lst; ReferenceManager rm;
    final Pattern push = Pattern.compile("^mov:g\\.w #0x([0-9a-fA-F]+):\\d+,@-SP$");

    int b(long a) throws Exception { return mem.getByte(toAddr(a)) & 0xff; }
    int w(long a) throws Exception { return (b(a) << 8) | b(a + 1); }
    static String hx(long v) { return "0x" + Long.toHexString(v); }

    public void run() throws Exception {
        p = currentProgram; mem = p.getMemory(); lst = p.getListing(); rm = p.getReferenceManager();
        boolean named = false;
        for (ghidra.program.model.listing.Function f : p.getFunctionManager().getFunctions(true)) if (f.getName().equals(NAMES[0])) named = true;
        if (named) for (int h = 0; h < 5; h++) { long a = 0; for (ghidra.program.model.listing.Function f : p.getFunctionManager().getFunctions(true)) if (f.getName().equals(NAMES[h])) { a = f.getEntryPoint().getOffset(); break; } HELPERS[h] = a; }
        final String out = System.getProperty("user.home") + File.separator + "H8TableUseReport.txt";
        Thread t = new Thread(() -> {
            try { work(out); } catch (Throwable e) {
                try { PrintWriter pw = new PrintWriter(new FileWriter(out + ".err")); e.printStackTrace(pw); pw.close(); } catch (Exception x) { }
            }
        });
        t.setDaemon(true); t.start();
        println("H8TableUseReport started (APPLY=" + APPLY + "), report: " + out);
    }

    // A header signature: kind 2 or 3, then a RAM cell pointer 0xF0C0..0xF0DF at +2.
    boolean isHeaderSig(long x) throws Exception {
        int k = b(x); int c = w(x + 2);
        return (k == 2 || k == 3) && c >= 0xF0C0 && c <= 0xF0DF;
    }

    // The two nearest literal pushes before a call: last push = bank, earlier = offset.
    long resolve(Instruction ci) throws Exception {
        long[] v = new long[2]; int n = 0; Instruction c = ci.getPrevious(); int g = 0;
        while (c != null && n < 2 && g++ < 10) {
            if (c.getFlowType().isCall() || c.getFlowType().isJump()) break;
            Matcher m = push.matcher(c.toString().trim());
            if (m.matches()) v[n++] = Long.parseLong(m.group(1), 16);
            c = c.getPrevious();
        }
        return n < 2 ? -1 : (v[0] & 0xff) * 0x10000L + v[1];
    }

    void work(String outPath) throws Exception {
        PrintWriter o = new PrintWriter(new FileWriter(outPath));
        o.println("H8 TABLE USE REPORT, program " + p.getName() + (APPLY ? "  [APPLY]" : "  [read-only]"));
        Map<Long, List<Long>> tableSites = new TreeMap<>();   // flat table target -> call instruction addresses (negative = selector array)
        Map<Long, Long> axisCallRec = new HashMap<>();         // axis call instruction -> flat record address
        Map<Long, List<Long>> axisSites = new TreeMap<>();
        Map<Long, Integer> selectorArrays = new TreeMap<>();
        int[] sites = new int[5], lit = new int[5], hasRef = new int[5];
        List<String> unresolved = new ArrayList<>();

        for (int h = 0; h < 5; h++) {
            if (HELPERS[h] == 0) continue;
            for (Reference r : rm.getReferencesTo(toAddr(HELPERS[h]))) {
                if (!r.getReferenceType().isCall()) continue;
                Instruction ci = lst.getInstructionAt(r.getFromAddress()); if (ci == null) continue;
                sites[h]++;
                long flat = resolve(ci);
                if (flat < 0) {
                    Function f = p.getFunctionManager().getFunctionContaining(r.getFromAddress());
                    unresolved.add(NAMES[h] + " @" + r.getFromAddress() + " in " + (f == null ? "?" : f.getName()));
                    continue;
                }
                lit[h]++;
                for (Reference q : rm.getReferencesFrom(ci.getAddress())) if (q.getToAddress().getOffset() == flat) { hasRef[h]++; break; }
                long site = ci.getAddress().getOffset();
                if (h == 1) { axisCallRec.put(site, flat); axisSites.computeIfAbsent(flat, k -> new ArrayList<>()).add(site); }
                else if (h == 0 || h == 4) tableSites.computeIfAbsent(flat, k -> new ArrayList<>()).add(site);
                else selectorArrays.merge(flat, 1, Integer::sum);
            }
        }
        for (int h = 0; h < 5; h++)
            o.println(NAMES[h] + " " + hx(HELPERS[h]) + ": call sites " + sites[h] + ", literal " + lit[h] + ", call->target ref present " + hasRef[h]);
        o.println("Unresolved (" + unresolved.size() + ", target comes from a register or the caller):");
        for (String s : unresolved) o.println("  " + s);

        o.println("\nSELECTOR ARRAYS (" + selectorArrays.size() + "), 8 entries of {word bank, word offset}:");
        for (long a : selectorArrays.keySet()) {
            Set<Long> uniq = new TreeSet<>();
            for (int i = 0; i < 8; i++) uniq.add(w(a + i * 4) * 0x10000L + w(a + i * 4 + 2));
            StringBuilder sb = new StringBuilder("  " + hx(a) + " callers=" + selectorArrays.get(a) + (uniq.size() == 1 ? " all entries identical:" : " distinct entries:"));
            for (long fl : uniq) { sb.append(" ").append(hx(fl)); tableSites.computeIfAbsent(fl, k -> new ArrayList<>()).add(-a); }
            o.println(sb);
        }

        Map<Integer, List<Long>> outCell = new TreeMap<>();
        o.println("\nAXIS RECORDS (" + axisSites.size() + "): out cell, input cell, point count");
        for (long a : axisSites.keySet()) {
            int out = w(a), in = w(a + 2), cnt = w(a + 4);
            boolean ok = out >= RAM_LO && in >= RAM_LO && cnt >= 2 && cnt <= 300;
            o.println(String.format("  %s callers=%d out=%04X in=%04X count=%d%s", hx(a), axisSites.get(a).size(), out, in, cnt, ok ? "" : "  SUSPECT"));
            if (ok) outCell.computeIfAbsent(out, k -> new ArrayList<>()).add(a);
        }
        o.println("\nOUT CELLS (cell, number of axis records writing it):");
        for (int c : outCell.keySet()) o.println(String.format("  %04X x%d", c, outCell.get(c).size()));

        // Tables
        o.println("\nTABLES (" + tableSites.size() + " targets). pair= by cell identity, flow= by control flow from the call sites:");
        int micro = 0; List<Long> microAddrs = new ArrayList<>(); int valid = 0, bad = 0, idUnique = 0, idAmb = 0, flowUnique = 0, flowMulti = 0, flowNone = 0, untyped = 0, typedNow = 0, marked = 0;
        List<long[]> toApply = new ArrayList<>();
        Map<Long, String> bm = new LinkedHashMap<>();
        for (long a : tableSites.keySet()) {
            int kind = b(a);
            int c1 = w(a + 2), c2 = kind == 3 ? w(a + 4) : -1;
            boolean ok = (kind == 2 || kind == 3) && c1 >= RAM_LO && (kind == 2 || c2 >= RAM_LO);
            Data d = lst.getDataAt(toAddr(a));
            boolean defined = d != null && d.isDefined();
            int refs = rm.getReferenceCountTo(toAddr(a));
            List<Long> callers = new ArrayList<>(); boolean viaSel = false;
            for (long s : tableSites.get(a)) { if (s > 0) callers.add(s); else viaSel = true; }
            if (!ok) { bad++; o.println(String.format("  %s kind=%d NOT-A-LOOKUP-HEADER callers=%d%s data=%s", hx(a), kind, callers.size(), viaSel ? "+selector" : "", d == null ? "-" : d.getDataType().getName())); continue; }
            int hdrSize = kind == 3 ? 7 : 4;
            if (isHeaderSig(a + hdrSize) || isHeaderSig(a + hdrSize + 1)) {
                micro++; microAddrs.add(a);
                o.println(String.format("  %s kind=%d cell=%04X%s callers=%d%s MICRO-RECORD (body is the next header, no value data) data=%s", hx(a), kind, c1, kind == 3 ? String.format("/%04X", c2) : "", callers.size(), viaSel ? "+selector" : "", d == null ? "-" : d.getDataType().getName()));
                continue;
            }
            valid++;
            int[] cells = kind == 3 ? new int[] { c1, c2 } : new int[] { c1 };
            String id; int n1 = outCell.containsKey(c1) ? outCell.get(c1).size() : 0, n2 = kind == 3 ? (outCell.containsKey(c2) ? outCell.get(c2).size() : 0) : 1;
            if (n1 == 0 || n2 == 0) id = "NO-AXIS"; else if (n1 == 1 && n2 == 1) { id = "UNIQUE"; idUnique++; } else { id = "AMBIGUOUS"; idAmb++; }
            // flow pairing
            String[] fr = new String[cells.length]; boolean anyNone = false, anyMulti = false;
            for (int i = 0; i < cells.length; i++) {
                Set<Long> recs = new TreeSet<>();
                for (long site : callers) {
                    Deque<Address> q = new ArrayDeque<>(); Set<Address> seen = new HashSet<>(); q.add(toAddr(site)); int steps = 0;
                    while (!q.isEmpty() && steps++ < 600) {
                        Address cur = q.poll(); Instruction in = lst.getInstructionAt(cur); if (in == null) continue;
                        List<Address> preds = new ArrayList<>();
                        Instruction prev = in.getPrevious();
                        if (prev != null && prev.getFallThrough() != null && prev.getFallThrough().equals(cur)) preds.add(prev.getAddress());
                        for (Reference r : rm.getReferencesTo(cur)) {
                            RefType rt = r.getReferenceType();
                            if ((rt.isJump() || rt.isConditional() || rt.isFallthrough()) && lst.getInstructionAt(r.getFromAddress()) != null) preds.add(r.getFromAddress());
                        }
                        for (Address pa : preds) {
                            if (!seen.add(pa)) continue;
                            Long rec = axisCallRec.get(pa.getOffset());
                            if (rec != null && w(rec) == cells[i]) { recs.add(rec); continue; }
                            q.add(pa);
                        }
                    }
                }
                if (recs.isEmpty()) { fr[i] = "none"; anyNone = true; }
                else { StringBuilder sb = new StringBuilder(); for (long r : recs) sb.append(sb.length() > 0 ? "," : "").append(hx(r)); fr[i] = sb.toString(); if (recs.size() > 1) anyMulti = true; }
            }
            String flow = callers.isEmpty() ? "FLOW-N/A(selector-only)" : anyNone ? "FLOW-NONE" : anyMulti ? "FLOW-MULTI" : "FLOW-UNIQUE";
            if (!callers.isEmpty()) { if (anyNone) flowNone++; else if (anyMulti) flowMulti++; else flowUnique++; }
            if (!defined) untyped++;
            o.println(String.format("  %s kind=%d cell=%04X%s callers=%d%s data=%s refsTo=%d pair=%s flow=%s axes=%s",
                hx(a), kind, c1, kind == 3 ? String.format("/%04X", c2) : "", callers.size(), viaSel ? "+selector" : "", d == null ? "-" : d.getDataType().getName(), refs, id, flow, String.join(" | ", fr)));
            if (APPLY) {
                if (!defined) toApply.add(new long[] { a, kind == 3 ? 7 : 4 });
                if (flow.equals("FLOW-UNIQUE")) bm.put(a, "axis " + String.join(" / ", fr));
            }
        }
        o.println("\nSUMMARY: targets " + tableSites.size() + ", valid headers " + valid + ", not headers " + bad
            + " | pairing by cell: unique " + idUnique + ", ambiguous " + idAmb
            + " | by flow: unique " + flowUnique + ", multi " + flowMulti + ", none " + flowNone
            + " | valid headers still untyped " + untyped + " | micro-records (excluded) " + micro);
        o.println("FLOW-NONE means no axis call for that cell was found earlier in the same function: usually a dedicated cell written by a separate update routine (check the out-cell table above).");

        if (APPLY) {
            int tx = p.startTransaction("H8TableUseReport apply");
            try {
                for (long m : microAddrs) {
                    Address ma = toAddr(m);
                    for (Bookmark bk : p.getBookmarkManager().getBookmarks(ma)) if (bk.getCategory().equals("H8539F-TABLE-AXIS-FLOW")) p.getBookmarkManager().removeBookmark(bk);
                    p.getBookmarkManager().setBookmark(ma, BookmarkType.NOTE, "H8539F-TABLE-DEGENERATE", "header-only micro-record: the body is the next table header, not value data (called through the lookup helpers)");
                }
                for (long[] x : toApply) {
                    Address a = toAddr(x[0]);
                    lst.clearCodeUnits(a, a.add(x[1] - 1), false);
                    lst.createData(a, new ArrayDataType(ByteDataType.dataType, (int) x[1], 1)); typedNow++;
                }
                for (Map.Entry<Long, String> e : bm.entrySet()) { p.getBookmarkManager().setBookmark(toAddr(e.getKey()), BookmarkType.NOTE, "H8539F-TABLE-AXIS-FLOW", e.getValue()); marked++; }
            } finally { p.endTransaction(tx, true); }
            o.println("APPLIED: typed " + typedNow + " headers, added " + marked + " bookmarks. Save the program to keep them.");
        }
        o.close();
    }
}
