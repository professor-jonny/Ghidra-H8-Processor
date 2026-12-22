// ApplyTableRecordTypes.java
// Creates the table record structs in /H8 and types the table parameter of the shared lookup helpers.
// Run it AFTER FixTableLookupInterpStorage.java: that script resets the "table" parameter to void*,
// this one then sets it to the struct pointer while keeping the custom storage. Safe to run twice.
// Functions are found by name; any that is missing is reported and skipped (e.g. an unnamed TCU helper).
//
// Layouts (all big-endian, verified 2026-12-22 against ROM records in the RVR 21000011 ECU):
//   table_record_hdr    : +0 mode (2=1D, 3=2D), +1 offset, +2 ptr axis1 RAM word, +4 ptr axis2 word (2D) or data (1D),
//                         +6 row stride (2D) ; 1D data from +4, 2D data from +7
//   table_select_entry  : +0 ep_val word, +2 ptr to table_record_hdr (array of 8 chosen by F1FC & 7)
//   table_record_hdr16  : word-sized variant used by table_3axis_interp_triple (layout from code only, 1D instance seen)
// @category H8
import ghidra.app.script.GhidraScript;
import ghidra.program.model.data.*;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.SourceType;

public class ApplyTableRecordTypes extends GhidraScript {
    @Override
    public void run() throws Exception {
        int tx = currentProgram.startTransaction("Apply table record types");
        try {
            DataTypeManager dtm = currentProgram.getDataTypeManager();
            CategoryPath cp = new CategoryPath("/H8");
            DataType ushortPtr = new PointerDataType(UnsignedShortDataType.dataType, 2, dtm);

            StructureDataType h = new StructureDataType(cp, "table_record_hdr", 0);
            h.add(ByteDataType.dataType, 1, "mode", "2 = 1D table, 3 = 2D table");
            h.add(ByteDataType.dataType, 1, "offset", "added to every data byte before interpolation");
            h.add(ushortPtr, 2, "axis1_idx_ptr", "RAM word: low byte = axis 1 index, high byte = fraction");
            h.add(ushortPtr, 2, "axis2_idx_ptr_or_data", "2D: axis 2 RAM word. 1D: first two data bytes");
            h.add(ByteDataType.dataType, 1, "row_stride_2d", "2D only: bytes per row. 2D data at +7, 1D data at +4");
            DataType hdr = dtm.resolve(h, DataTypeConflictHandler.REPLACE_HANDLER);

            StructureDataType e = new StructureDataType(cp, "table_select_entry", 0);
            e.add(UnsignedShortDataType.dataType, 2, "ep_val", "first argument for table_lookup_interp");
            e.add(new PointerDataType(hdr, 2, dtm), 2, "table", "pointer to a table_record_hdr");
            DataType sel = dtm.resolve(e, DataTypeConflictHandler.REPLACE_HANDLER);

            StructureDataType w = new StructureDataType(cp, "table_record_hdr16", 0);
            w.add(UnsignedShortDataType.dataType, 2, "mode", "3 = 2D, otherwise 1D");
            w.add(ShortDataType.dataType, 2, "offset", "added to every data word");
            w.add(ushortPtr, 2, "axis1_idx_ptr", "RAM word: low byte index, high byte fraction");
            w.add(ushortPtr, 2, "axis2_idx_ptr_or_data", "2D: axis 2 RAM word. 1D: first data word");
            w.add(ShortDataType.dataType, 2, "row_stride_2d", "2D only: words per row. 2D data at +10, 1D data at +6");
            DataType hdr16 = dtm.resolve(w, DataTypeConflictHandler.REPLACE_HANDLER);

            apply("table_lookup_interp", new PointerDataType(hdr, 2, dtm));
            apply("table_lookup_indexed", new PointerDataType(sel, 2, dtm));
            apply("table_3axis_interp_triple", new PointerDataType(hdr16, 2, dtm));
        } finally {
            currentProgram.endTransaction(tx, true);
        }
    }

    private void apply(String name, DataType t) throws Exception {
        Function f = null;
        for (Function c : currentProgram.getFunctionManager().getFunctions(true)) {
            if (c.getName().equals(name)) { f = c; break; }
        }
        if (f == null) { println(name + ": not found, skipped"); return; }
        if (f.getParameterCount() < 2) { println(name + ": fewer than 2 parameters (run FixTableLookupInterpStorage first), skipped"); return; }
        Parameter p = f.getParameter(1);
        p.setDataType(t, SourceType.USER_DEFINED);
        println(name + " @ " + f.getEntryPoint() + ": table -> " + p.getDataType().getName() + " storage=" + p.getVariableStorage());
    }
}
