// Copies your function names, labels and comments from an annotated program of the same ROM into the
// current program (a copy of a clean import), by address. Signatures, types and calling conventions are
// not copied, so the clean decompiler output is kept. The annotated program is only read.
//@category H8539F

import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;
import ghidra.util.task.TaskMonitor;

public class H8PortNames extends GhidraScript {

    @Override
    public void run() throws Exception {
        Program from = askProgram("Select your annotated program of the same ROM");
        if (from == null) {
            return;
        }
        if (from.getDomainFile().getPathname().equals(currentProgram.getDomainFile().getPathname())) {
            popup("That is the current program. Open a copy of the clean import and pick the annotated one.");
            return;
        }
        println(port(from, currentProgram, monitor));
    }

    public String port(Program from, Program to, TaskMonitor mon) throws Exception {
        int functions = 0, labels = 0, comments = 0, failed = 0;
        StringBuilder unmatched = new StringBuilder();
        int noFunction = 0;
        for (Function f : from.getFunctionManager().getFunctions(true)) {
            mon.checkCancelled();
            if (f.getSymbol().getSource() != SourceType.USER_DEFINED
                    && f.getSymbol().getSource() != SourceType.IMPORTED) {
                continue;
            }
            Address at = same(to, f.getEntryPoint());
            Function mine = at == null ? null : to.getFunctionManager().getFunctionAt(at);
            if (mine == null) {
                noFunction++;
                unmatched.append("  ").append(f.getEntryPoint()).append(' ').append(f.getName()).append('\n');
                continue;
            }
            try {
                mine.setName(f.getName(), SourceType.USER_DEFINED);
                functions++;
            }
            catch (Exception e) {
                failed++;
            }
        }
        SymbolIterator symbols = from.getSymbolTable().getAllSymbols(false);
        while (symbols.hasNext()) {
            mon.checkCancelled();
            Symbol s = symbols.next();
            if (s.getSymbolType() != SymbolType.LABEL || !s.getAddress().isMemoryAddress()
                    || (s.getSource() != SourceType.USER_DEFINED && s.getSource() != SourceType.IMPORTED)) {
                continue;
            }
            Address at = same(to, s.getAddress());
            if (at == null || to.getSymbolTable().getGlobalSymbol(s.getName(), at) != null) {
                continue;
            }
            try {
                Symbol made = to.getSymbolTable().createLabel(at, s.getName(), SourceType.USER_DEFINED);
                if (s.isPrimary()) {
                    made.setPrimary();
                }
                labels++;
            }
            catch (Exception e) {
                failed++;
            }
        }
        Listing source = from.getListing();
        Listing target = to.getListing();
        for (CommentType type : CommentType.values()) {
            for (Address a : source.getCommentAddressIterator(type, from.getMemory(), true)) {
                mon.checkCancelled();
                Address at = same(to, a);
                if (at != null && target.getComment(type, at) == null) {
                    target.setComment(at, type, source.getComment(type, a));
                    comments++;
                }
            }
        }
        return "Ported " + functions + " function names, " + labels + " labels, " + comments + " comments; "
            + failed + " failed; " + noFunction + " named functions have no function at that address:\n" + unmatched;
    }

    private static Address same(Program program, Address a) {
        Address at = program.getAddressFactory().getAddress(a.toString());
        return at != null && program.getMemory().contains(at) ? at : null;
    }
}
