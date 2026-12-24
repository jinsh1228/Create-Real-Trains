package net.createrealtrain;

import com.google.common.collect.ArrayTable;
import com.google.common.collect.ForwardingTable;
import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import java.util.Collection;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import static net.createrealtrain.E235CellBlock.*;

/** The stock transition table repeats every profile for every other profile.
 * All four door states can instead share one index of the canonical BlockStates. */
final class E235CellTransitions extends ForwardingTable<Property<?>,Comparable<?>,BlockState> {
    private final BlockState[] states;
    private final int current;

    static BlockState[] index(Collection<BlockState> definitions) {
        var states=new BlockState[definitions.size()];
        for (var state:definitions) states[id(state)]=state;
        return states;
    }

    private static int id(BlockState state) {
        return state.getValue(PROFILE)*4 + (state.getValue(OPEN) ? 1 : 0) + (state.getValue(TRANSITING) ? 2 : 0);
    }

    E235CellTransitions(BlockState[] states,BlockState current) {
        this.states=states;
        this.current=id(current);
    }

    @Override public BlockState get(Object key,Object value) {
        int next;
        if (key==PROFILE && value instanceof Integer p && p>=0 && p<states.length/4)
            next=p*4+(current&3);
        else if (key==OPEN && value instanceof Boolean open)
            next=(current&~1) | (open ? 1 : 0);
        else if (key==TRANSITING && value instanceof Boolean moving)
            next=(current&~2) | (moving ? 2 : 0);
        else return null;
        return next==current ? null : states[next];
    }

    // StateHolder uses only get(). Materialize a conventional view on demand if
    // another mod inspects the table, without pinning any quadratic data.
    @Override protected Table<Property<?>,Comparable<?>,BlockState> delegate() {
        Table<Property<?>,Comparable<?>,BlockState> table=HashBasedTable.create();
        for (var property:states[current].getProperties()) {
            for (var value:property.getPossibleValues()) {
                var target=get(property,value);
                if (target!=null) table.put(property,value,target);
            }
        }
        return ArrayTable.create(table);
    }
}
