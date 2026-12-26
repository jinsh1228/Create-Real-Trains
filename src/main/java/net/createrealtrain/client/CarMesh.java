package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import net.createrealtrain.integration.CabLights;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;
import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Each batch shares its door transform and render pass. */
final class CarMesh {
    private static final RenderStateShard.ShaderStateShard SALOON_SHADER = new RenderStateShard.ShaderStateShard(GameRenderer::getRendertypeEyesShader);
    // Preserve the original print resolution and cull the back of the exterior decals.
    private static final RenderType DOOR_WARNING = RenderType.entityCutout(id("textures/car/door_warning.png"));
    private static final RenderType DOOR_SAFETY = RenderType.entityCutout(id("textures/car/door_safety.png"));
    private static ResourceManager source;
    private static final Map<String, Model> cache = new HashMap<>();
    record Screen(float x, float y, float z, Quaternionf rotation, Vector3f normal, float width, float height, int kind) {}
    record Model(Batch[] batches, String[] groups, Screen[] screens, RenderType solid, RenderType emission, RenderType saloon, Windshield windshield, N700SSeatRows seats) {}

    record Batch(int door, boolean firstLeaf, int bogie, int wheel, int layer, CabLights cabLamp, boolean collectorBase,
                 boolean handle, float[] vertices, float[] normals, byte[] saloonTints, E235Paint paint) {
        private RenderType surface(Model model,boolean mains) {
            return switch (layer) {
                case 1 -> E235Glazing.LAYER;
                case 6 -> mains ? model.emission() : model.solid();
                case 8 -> DOOR_WARNING;
                case 9 -> DOOR_SAFETY;
                case 10 -> RenderType.entityCutout(id("textures/car/cab_poster.png"));
                default -> model.solid();
            };
        }

        void draw(PoseStack.Pose pose, MultiBufferSource buffers, int lighting, Model model, Vec3 eye,
                  CabLights active, boolean shaderSaloon, net.createrealtrain.E235Auxiliary.Supply supply,int finish,boolean gpu) {
            drawRange(pose,buffers,lighting,model,eye,active,shaderSaloon,supply,finish,gpu,0,vertices.length);
        }

        void drawRange(PoseStack.Pose pose, MultiBufferSource buffers, int lighting, Model model, Vec3 eye,
                  CabLights active, boolean shaderSaloon, net.createrealtrain.E235Auxiliary.Supply supply,
                  int finish, boolean gpu, int first, int end) {
            int rgb=net.createrealtrain.E235Variant.lineColor(finish);
            boolean rapid=(finish&net.createrealtrain.E235Variant.RAPID)!=0;
            boolean mains=supply==net.createrealtrain.E235Auxiliary.Supply.NORMAL;
            boolean reserve=supply==net.createrealtrain.E235Auxiliary.Supply.RESERVE;
            int light = layer == 2 || layer == 6 ? LightTexture.FULL_BRIGHT : layer == 3 ?
                    LightTexture.pack(Math.max(13, LightTexture.block(lighting)), LightTexture.sky(lighting)) : lighting;
            int saloonLight = mains ? LightTexture.pack(15,0) :
                LightTexture.pack(Math.max(reserve ? 8 : 0,LightTexture.block(lighting)),LightTexture.sky(lighting));
            if (!mains && (layer==3 || layer==6 || layer==2 && cabLamp==CabLights.OFF)) light=saloonLight;
            if (layer==10) light=saloonLight;
            // Only the white UV swatch on the dedicated E5 belt receives this colour.
            // This pass is also used when a shader pack suppresses static mesh rendering.
            int colour = layer == 11 ? 0xff000000 | (finish == 0 ? 0xff2186 : finish & 0xffffff) : -1;
            if (cabLamp != CabLights.OFF) {
                if (cabLamp != active) {
                    light = lighting;
                    colour = cabLamp == CabLights.TAIL ? 0xff28141b : 0xff32373d;
                } else if (cabLamp == CabLights.TAIL) colour = 0xffff1325;
            }
            if (gpu && CarGpuMesh.draw(this,pose,model.solid(),eye,light,saloonLight,finish)) {
                if (rapid && paint!=null) {
                    // The thin rapid stripes are clipped to each individual panel.
                    var bands = buffers.getBuffer(model.solid());
                    for (int face=0; face<paint.mask.length; face++) {
                        byte mask=paint.mask[face];
                        if (mask==E235Paint.WALL || mask==E235Paint.LEAF || mask==E235Paint.HEADER)
                            paint.bands(bands,pose,light,vertices,face*20,rgb);
                    }
                }
                return;
            }
            VertexConsumer out = buffers.getBuffer(surface(model,mains));
            // Every corner of a face shares one normal. VertexConsumer's pose overloads
            // otherwise allocate a temporary vector for every position and every normal.
            var matrix = pose.pose();
            var pos = new Vector3f();
            var normal = new Vector3f();
            for (int v = first, n = first/20*3; v < end; n += 3) {
                boolean cabin = saloonTints != null && saloonTints[v/5] != 0;
                if (cabin && shaderSaloon) {
                    v += 20;
                    continue;
                }
                int faceLight = cabin ? saloonLight : light;
                boolean lampOff=false;
                if (layer==6 && !mains) {
                    // Use the centre of a complete fixture bay, not a camera or seat trigger.
                    double z=(vertices[v+2]+vertices[v+7]+vertices[v+12]+vertices[v+17])*.25;
                    lampOff=!reserve || vertices[v+1]>5.6f && Math.abs(z)>2.2 && Math.abs(z)<12.7;
                    faceLight=lampOff ? lighting : LightTexture.FULL_BRIGHT;
                }
                byte mask=finish==0 || paint==null ? 0 : paint.mask[v/20];
                if (rapid && (mask==E235Paint.WALL || mask==E235Paint.LEAF || mask==E235Paint.HEADER))
                    paint.bands(out,pose,faceLight,vertices,v,rgb);
                boolean painted=mask!=0 && mask!=E235Paint.WALL;
                int base=painted?E235Paint.base(mask,rgb,rapid):colour;
                pose.transformNormal(normals[n], layer==4 ? .46f+normals[n+1]*.54f :
                        layer==7 ? .25f+normals[n+1]*.75f : normals[n+1], normals[n+2],normal);
                for (int corner = 0; corner < 4; corner++, v += 5) {
                    int tint = layer == 4 || layer == 7 ? steelTint(eye, v, n) : lampOff ? 0xff989b99 : base;
                    matrix.transformPosition(vertices[v], vertices[v+1], vertices[v+2],pos);
                    out.addVertex(pos.x,pos.y,pos.z,tint,painted?paint.whiteU:vertices[v+3],
                            painted?paint.whiteV:vertices[v+4],OverlayTexture.NO_OVERLAY,faceLight,
                            normal.x,normal.y,normal.z);
                }
            }
        }

        void drawSaloonLight(PoseStack.Pose pose,MultiBufferSource buffers,Model model) {
            if (saloonTints == null) return;
            // With a shader pack these faces are drawn once, with baked light and normal depth occlusion.
            VertexConsumer out = buffers.getBuffer(model.saloon());
            var pos = new Vector3f();
            var normal = new Vector3f();
            for (int v=0,n=0;v<vertices.length;v+=20,n+=3) {
                if (saloonTints[v/5] == 0) continue;
                pose.transformNormal(normals[n],normals[n+1],normals[n+2],normal);
                for (int p=v;p<v+20;p+=5) {
                    int tint = Byte.toUnsignedInt(saloonTints[p/5]);
                    int argb=0xff000000 | tint<<16 | tint<<8 | (tint*98+50)/100;
                    pose.pose().transformPosition(vertices[p],vertices[p+1],vertices[p+2],pos);
                    out.addVertex(pos.x,pos.y,pos.z,argb,vertices[p+3],vertices[p+4],
                            OverlayTexture.NO_OVERLAY,LightTexture.FULL_BRIGHT,normal.x,normal.y,normal.z);
                }
            }
        }

        void drawDoorModule(PoseStack.Pose pose,MultiBufferSource buffers,int light,Model model,float boundary,boolean first) {
            var out = buffers.getBuffer(surface(model,false));
            float[] clipped = null;
            float sign = first ? 1 : -1;
            for (int face=0,n=0;face<vertices.length;face+=20,n+=3) {
                int inside = 0;
                for (int p=face;p<face+20;p+=5) if ((vertices[p+2]-boundary)*sign >= 0) inside++;
                if (inside == 0) continue;
                if (inside == 4) {
                    for (int p=face;p<face+20;p+=5) moduleVertex(pose,out,light,vertices,p,n);
                    continue;
                }
                if (clipped == null) clipped = new float[25];
                int count = 0;
                int previous = face+15;
                for (int p=face;p<face+20;p+=5) {
                    float a = vertices[previous+2], b = vertices[p+2];
                    boolean had = (a-boundary)*sign >= 0, has = (b-boundary)*sign >= 0;
                    if (had != has) {
                        float along = (boundary-a)/(b-a);
                        for (int i=0;i<5;i++) clipped[count*5+i] = vertices[previous+i]+along*(vertices[p+i]-vertices[previous+i]);
                        count++;
                    }
                    if (has) {
                        System.arraycopy(vertices,p,clipped,count*5,5);
                        count++;
                    }
                    previous = p;
                }
                if (count == 4) {
                    for (int p=0;p<20;p+=5) moduleVertex(pose,out,light,clipped,p,n);
                } else {
                    // The quad buffer accepts triangles by repeating their last vertex.
                    for (int p=5;p<(count-1)*5;p+=5) {
                        moduleVertex(pose,out,light,clipped,0,n);
                        moduleVertex(pose,out,light,clipped,p,n);
                        moduleVertex(pose,out,light,clipped,p+5,n);
                        moduleVertex(pose,out,light,clipped,p+5,n);
                    }
                }
            }
        }

        private void moduleVertex(PoseStack.Pose pose,VertexConsumer out,int light,float[] data,int p,int n) {
            out.addVertex(pose,data[p],data[p+1],data[p+2]).setColor(-1).setUv(data[p+3],data[p+4])
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,normals[n],normals[n+1],normals[n+2]);
        }

        private int steelTint(Vec3 eye, int vertex, int normal) {
            double dx = eye.x - vertices[vertex], dy = eye.y - vertices[vertex+1], dz = eye.z - vertices[vertex+2];
            double distance = Math.sqrt(Math.max(1e-8, dx*dx + dy*dy + dz*dz));
            double facing = (dx*normals[normal] + dy*normals[normal+1] + dz*normals[normal+2])/distance;
            // Brushed sheet reflects a broad band of skylight above a darker horizon.
            double reflectedY = 2*facing*normals[normal+1] - dy/distance;
            double horizon = (reflectedY - .12)*5;
            double grazing = 1 - Math.min(1, Math.abs(facing));
            // The satin window belt is less specular than the polished cant and lower skirt.
            double polish=layer==7 ? .36 : 1;
            double ground=(reflectedY+.29)*8;
            double reflection=32*reflectedY + 59/(1+horizon*horizon) - 28/(1+ground*ground)
                + 33*grazing*grazing;
            double value=(layer==7 ? 219 : 188)+polish*reflection;
            int r=(int)Math.clamp(value-12*polish*reflectedY,115,255);
            int g=(int)Math.clamp(value,115,255);
            int b=(int)Math.clamp(value+20*polish*reflectedY,115,255);
            return 0xff000000 | r<<16 | g<<8 | b;
        }
    }

    static void invalidate() {
        CarGpuMesh.clear();
        cache.clear();
    }

    static Model get(String variant) {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        if (source != manager) {
            source = manager;
            invalidate();
        }
        return cache.computeIfAbsent(variant, name -> load(manager, name));
    }

    private static Model load(ResourceManager manager, String variant) {
        boolean j = variant.startsWith("n700s_");
        boolean e5 = j || variant.startsWith("e5_");
        boolean yamanote = !e5 && !variant.startsWith("seibu_") && !variant.equals("e235_door");
        boolean drivingCab = !variant.equals("e235_motor") && !variant.equals("e235_saha");
        try (var data = new DataInputStream(new BufferedInputStream(new GZIPInputStream(
                manager.open(id("mesh/" + variant + ".mesh.gz")))))) {
            if (data.readInt() != 0x45323335) throw new IOException("Invalid E235 mesh header");
            var batches = new Batch[data.readUnsignedShort()];
            var groups = new String[batches.length];
            Windshield windshield = null;
            for (int i = 0; i < batches.length; i++) {
                String group = groups[i] = data.readUTF();
                String[] door = group.startsWith("door_") ? group.split("_") : null;
                int layer = data.readUnsignedByte();
                int faces = data.readInt();
                if (faces < 0 || faces > 500000) throw new IOException("Invalid E235 face count");
                float[] normals = new float[faces*3], vertices = new float[faces*20];
                for (int f = 0; f < faces; f++) {
                    for (int k = 0; k < 3; k++) normals[3*f+k] = data.readByte() / 127f;
                    for (int p = f*20; p < (f+1)*20; p+=5) {
                        for (int k=0; k<3; k++) vertices[p+k] = data.readShort() / 1000f;
                        vertices[p+3] = data.readUnsignedShort() / 65535f;
                        vertices[p+4] = data.readUnsignedShort() / 65535f;
                    }
                }
                byte[] saloonTints = yamanote && layer == 3 ? saloonTints(vertices,normals,drivingCab) : null;
                int wheel = group.startsWith("wheel_") ? Integer.parseInt(group.substring(6)) : -1;
                int bogie = group.startsWith("bogie_") ? Integer.parseInt(group.substring(6)) : wheel < 0 ? -1 : wheel / 2;
                if (layer == 2 || layer == 3 || layer == 10) {
                    // Ceiling luminaires and reflected cabin light illuminate surfaces from every direction.
                    for (int n=0; n<normals.length; n+=3) {
                        normals[n] *= .62f;
                        normals[n+1] = .67f + normals[n+1]*.33f;
                        normals[n+2] *= .62f;
                    }
                } else if (layer == 5 || layer == 11) {
                    // Painted panels pick up diffuse skylight while keeping the world's day and night lighting.
                    for (int n=0; n<normals.length; n+=3) {
                        normals[n] *= .66f;
                        normals[n+1] = .58f + normals[n+1]*.42f;
                        normals[n+2] *= .66f;
                    }
                }
                var cabLamp = switch (group) {
                    case "headlights" -> CabLights.HEAD;
                    case "taillights" -> CabLights.TAIL;
                    default -> CabLights.OFF;
                };
                if (yamanote && drivingCab && layer==0 && group.equals("shell") && windshield==null) {
                    windshield = Windshield.split(vertices,normals);
                    if (windshield!=null) {
                        vertices = java.util.Arrays.copyOf(vertices,vertices.length-windshield.faces()*20);
                        normals = java.util.Arrays.copyOf(normals,normals.length-windshield.faces()*3);
                    }
                }
                batches[i] = new Batch(door == null ? -1 : Integer.parseInt(door[1]),
                        door != null && door[2].equals("a"), bogie, wheel, layer, cabLamp, group.equals("ps33_base"), group.equals("cab_handle"), vertices, normals, saloonTints,
                        yamanote ? E235Paint.build(variant.equals("e235_legacy"),layer,door!=null,vertices) : null);
            }
            Screen[] screens = new Screen[data.readUnsignedShort()];
            for (int i=0; i<screens.length; i++) {
                float x = data.readFloat(), y = data.readFloat(), z = data.readFloat();
                Vector3f right = new Vector3f(data.readFloat(), data.readFloat(), data.readFloat());
                Vector3f up = new Vector3f(data.readFloat(), data.readFloat(), data.readFloat());
                float width = right.length(), height = up.length();
                right.normalize();
                up.normalize();
                Vector3f normal = right.cross(up, new Vector3f()).normalize();
                Quaternionf rotation = new Quaternionf().setFromNormalized(new Matrix3f(right, up, normal));
                screens[i] = new Screen(x, y, z, rotation, normal, width, height, data.readUnsignedByte());
            }
            if (data.read() != -1) throw new IOException("Unexpected data after E235 mesh");
            String atlas = j ? "n700s" : e5 ? "e5" : variant.startsWith("seibu_") ? "seibu_2071" : variant.equals("e235_legacy") ? variant : "e235";
            ResourceLocation texture = id("textures/car/" + atlas + ".png");
            var saloon = RenderType.create("createrealtrain_saloon",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,4096,
                RenderType.CompositeState.builder().setShaderState(SALOON_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(texture,false,false))
                    .setCullState(new RenderStateShard.CullStateShard(false)).createCompositeState(false));
            N700SSeatRows seats = null;
            if (j) {
                seats = new N700SSeatRows(Integer.parseInt(variant.substring(6)),batches,groups);
                int offset = 0;
                for (int i=0; i<batches.length; i++) {
                    if (batches[i] == null) continue;
                    groups[offset] = groups[i];
                    batches[offset++] = batches[i];
                }
                batches = java.util.Arrays.copyOf(batches,offset);
                groups = java.util.Arrays.copyOf(groups,offset);
            }
            return new Model(batches,groups,screens,RenderType.entityCutoutNoCull(texture),RenderType.eyes(texture),saloon,windshield,seats);
        } catch (IOException ex) {
            throw new UncheckedIOException("Unable to load rolling stock mesh " + variant, ex);
        }
    }

    private static byte[] saloonTints(float[] vertices,float[] normals,boolean drivingCab) {
        byte[] tints = new byte[vertices.length/5];
        for (int v=0,n=0;v<vertices.length;v+=20,n+=3) {
            if (drivingCab && vertices[v+2]<-13.35f) continue;
            for (int p=v;p<v+20;p+=5) {
                double height = Math.max(0,5.876-vertices[p+1]);
                double left = lineLight(-1.623-vertices[p],height,normals[n],normals[n+1]);
                double right = lineLight(1.623-vertices[p],height,normals[n],normals[n+1]);
                // The two LED rows light the surfaces they face. Light bouncing off the saloon panels supplies
                // the remaining illumination, including the ceiling, seat backs and the underside of the shelves.
                tints[p/5] = (byte)Math.round(118+45*Math.min(1,(left+right)*2.1));
            }
        }
        return tints;
    }

    private static double lineLight(double across,double height,float nx,float ny) {
        double distanceSquared = Math.max(.36,across*across+height*height);
        return height*Math.max(0,nx*across+ny*height)/(distanceSquared*Math.sqrt(distanceSquared));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("create_real_trains", path);
    }
    private CarMesh() {}
}
