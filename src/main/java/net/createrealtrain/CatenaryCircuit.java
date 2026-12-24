package net.createrealtrain;

import com.george_vi.electroenergetics.simulation.util.SparseMatrix;
import com.george_vi.electroenergetics.simulation.util.SparseRow;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.BitSet;
import java.util.concurrent.atomic.AtomicReference;

/** In-place Cholesky for large CEE conductance networks. Each solve owns its work buffers. */
public final class CatenaryCircuit {
    private CatenaryCircuit() {}

    // Keep at most one completed grid (up to 32 MiB of doubles). A checkout removes
    // it from the slot, so two simultaneous solves can never touch the same rows.
    private static final AtomicReference<SparseMatrix> IDLE = new AtomicReference<>();

    public static boolean reusable(int size) {
        return size>=128 && size<=2048;
    }

    public static SparseMatrix take(int size) {
        var matrix=IDLE.get();
        if (matrix==null || matrix.size!=size || !IDLE.compareAndSet(matrix,null)) return null;
        for (var row:matrix.data) {
            var columns=row.getFlatNz();
            // CEE swaps the last entry into the removed slot. Removing slot zero
            // visits only live entries and retains the grown index arrays.
            for (int left=row.getFlatNzSize(); left>0; left--) row.put(columns[0],0);
        }
        return matrix;
    }

    public static void release(SparseMatrix matrix) {
        if (reusable(matrix.size)) IDLE.set(matrix);
    }

    public static double[] solve(SparseMatrix network, double[] current) {
        int n=current.length;
        SparseRow[] rows=network.data;
        // A column only needs rows with an existing connection or a common earlier
        // neighbour. Keep the row's own index order for exactly the same subtractions.
        var links=new BitSet[n];
        var below=new IntArrayList[n];
        for (int i=0;i<n;i++) {
            links[i]=new BitSet();
            var row=rows[i];
            int[] cols=row.getFlatNz();
            for (int p=0;p<row.getFlatNzSize();p++)
                if (cols[p]<i) links[cols[p]].set(i);
        }

        var candidates=new BitSet(n);
        for (int i=0;i<n;i++) {
            var pivot=rows[i];
            var cols=pivot.getFlatNz();
            candidates.clear();
            candidates.or(links[i]);
            double diagonal=pivot.get(i);
            for (int p=0;p<pivot.getFlatNzSize();p++) {
                int k=cols[p];
                if (k>=i) continue;
                double a=pivot.get(k);
                diagonal-=a*a;
                candidates.or(links[k]);
            }
            if (diagonal<=0) return new double[n];
            double scale=Math.sqrt(diagonal);
            pivot.put(i,scale);
            var column=below[i]=new IntArrayList();
            for (int j=candidates.nextSetBit(i+1);j>=0;j=candidates.nextSetBit(j+1)) {
                var row=rows[j];
                double residual=row.get(i);
                int[] indices=row.getFlatNz();
                for (int p=0;p<row.getFlatNzSize();p++) {
                    int k=indices[p];
                    if (k<i) residual-=row.get(k)*pivot.get(k);
                }
                double value=residual/scale;
                // Match CEE's zero-entry handling, including exact cancellation.
                if (value!=0) {
                    row.put(i,value);
                    links[i].set(j);
                    column.add(j);
                }
            }
        }

        double[] voltage=new double[n];
        for (int i=0;i<n;i++) {
            var row=rows[i];
            double value=current[i];
            var cols=row.getFlatNz();
            for (int p=0;p<row.getFlatNzSize();p++)
                if (cols[p]<i) value-=row.get(cols[p])*voltage[cols[p]];
            voltage[i]=value/row.get(i);
        }
        for (int i=n-1;i>=0;i--) {
            double value=voltage[i];
            var column=below[i];
            for (int p=0;p<column.size();p++) {
                int j=column.getInt(p);
                value-=rows[j].get(i)*voltage[j];
            }
            voltage[i]=value/rows[i].get(i);
        }
        return voltage;
    }
}
