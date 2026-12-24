package net.createrealtrain.integration;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

/** Passenger landmarks and station furniture for the metre-scale test line. */
final class YamanoteSceneryQa {
    private record Station(int z, String name, String english, String code, Block columns) {}
    private static final Station[] STATIONS = {
        new Station(0, "西日暮里", "Nishi-Nippori", "JY 08", Blocks.POLISHED_ANDESITE),
        new Station(800, "田端", "Tabata", "JY 09", Blocks.GRAY_CONCRETE),
        new Station(2400, "駒込", "Komagome", "JY 10", Blocks.SMOOTH_QUARTZ)
    };
    private static final int GROUND = -61;
    private static final int PLATFORM = -59;
    private static final int ROOF = -53;

    private YamanoteSceneryQa() {}

    static void slice(ServerLevel level, int z) {
        for (Station s : STATIONS) {
            int along = z-s.z;
            if (Math.abs(along) <= 144) {
                platform(level, s, along, z);
                break;
            }
        }
        if (z < -145 || z > 2544) return;
        int bay = Math.floorDiv(z+145,48);
        int depth = Math.floorMod(z+145,48);
        if (depth >= 7 && depth < 29) {
            boolean depot = z > 490 && z < 1080;
            int floors = depot ? 2 : 2+Math.floorMod(bay*7,4);
            building(level,z,bay,depth,floors,depot);
        }
        if (z > 1300 && z < 2360) {
            // Retaining wall and planted bank on the approach to Komagome.
            for (int y=GROUND+1;y<=GROUND+3;y++) put(level,-2,y,z,Blocks.STONE_BRICKS);
            put(level,-3,GROUND+3,z,Blocks.GRASS_BLOCK);
            if (Math.floorMod(z,10)<6) put(level,-3,GROUND+4,z,
                Math.floorMod(z,31)<12 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.AZALEA_LEAVES);
        }
        if (z >= 0 && z <= 2400 && z%100==0) {
            put(level,3,GROUND+1,z,Blocks.POLISHED_ANDESITE);
            sign(level,4,GROUND+1,z,Direction.EAST,"キロ程",String.format(java.util.Locale.ROOT,"%.1f km",z/1000d),"西日暮里起点","");
        }
        for (int center : new int[]{285,1168,2016}) {
            int gap=Math.abs(z-center);
            if (gap>3) continue;
            for (int x=-3;x<=21;x++) {
                put(level,x,-50,z,gap==3 ? Blocks.CYAN_TERRACOTTA : Blocks.STONE);
                if (gap==3) put(level,x,-49,z,Blocks.IRON_BARS);
            }
            if (gap==2) for (int y=GROUND+1;y<-50;y++) {
                put(level,-3,y,z,Blocks.STONE_BRICKS);
                put(level,21,y,z,Blocks.STONE_BRICKS);
            }
        }
    }

    private static void platform(ServerLevel level, Station station, int along, int z) {
        if (Math.abs(along) <= 126) {
            for (int x=11;x<=17;x++) put(level,x,ROOF,z,
                x==11 ? Blocks.LIGHT_GRAY_CONCRETE : Blocks.SMOOTH_STONE_SLAB);
            if (Math.floorMod(along,18)==0) {
                for (int y=PLATFORM+1;y<ROOF;y++) put(level,15,y,z,station.columns);
                for (int x=12;x<=16;x++) put(level,x,ROOF-1,z,Blocks.SMOOTH_QUARTZ_SLAB);
            }
            if (Math.floorMod(along,12)<3) put(level,13,ROOF,z,Blocks.SEA_LANTERN);
        }
        // Leave the tactile strip and all gate openings clear along the full length.
        if (Math.floorMod(along+96,52)==0 && Math.abs(along)<125) {
            for (int y=PLATFORM+1;y<=PLATFORM+3;y++) put(level,16,y,z,station.columns);
            sign(level,15,PLATFORM+3,z,Direction.WEST,station.code,station.name,station.english,"山手線");
        }
        if (Math.floorMod(along+88,52)<3 && Math.abs(along)<123)
            put(level,15,PLATFORM+1,z,Blocks.SMOOTH_QUARTZ_SLAB);
    }

    private static void building(ServerLevel level, int z, int bay, int depth, int floors, boolean depot) {
        int front=20+Math.floorMod(bay,3), rear=front+7, height=floors*3+1;
        Block wall=depot ? Blocks.LIGHT_GRAY_CONCRETE
            : switch (Math.floorMod(bay,4)) {
                case 0 -> Blocks.BRICKS;
                case 1 -> Blocks.WHITE_TERRACOTTA;
                case 2 -> Blocks.SMOOTH_SANDSTONE;
                default -> Blocks.LIGHT_GRAY_TERRACOTTA;
            };
        for (int y=1;y<height;y++) {
            boolean window = y>=2 && y%3!=1 && depth%5>=1 && depth%5<=3;
            put(level,front,GROUND+y,z,window ? Blocks.GRAY_STAINED_GLASS : wall);
            put(level,rear,GROUND+y,z,wall);
            if (depth==7 || depth==28)
                for (int x=front+1;x<rear;x++) put(level,x,GROUND+y,z,wall);
        }
        for (int x=front;x<=rear;x++) put(level,x,GROUND+height,z,Blocks.SMOOTH_STONE);
    }

    private static void sign(ServerLevel level,int x,int y,int z,Direction facing,String... lines) {
        var at=new BlockPos(x,y,z);
        level.setBlock(at,Blocks.BIRCH_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING,facing),Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(at) instanceof SignBlockEntity be) {
            var text=new SignText();
            for (int i=0;i<lines.length;i++) text=text.setMessage(i,Component.literal(lines[i]));
            be.setText(text,true);
        }
    }

    private static void put(ServerLevel level,int x,int y,int z,Block block) {
        var state=block.defaultBlockState();
        if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT))
            state=state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT,true);
        level.setBlock(new BlockPos(x,y,z),state,Block.UPDATE_CLIENTS);
    }
}
