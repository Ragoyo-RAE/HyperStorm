package dev.ragoyo.hyperstorm.client;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Axis-aligned 3D volume bounds; the shader ray-marches all visible cloud/weather detail. */
public final class StormVisualRenderer {
 private static final int[][] FACES={{4,5,6,7},{1,0,3,2},{5,1,2,6},{0,4,7,3},{7,6,2,3},{0,1,5,4}};
 private StormVisualRenderer() {}
 public static void render(WorldRenderContext c) {
  if(c.world()==null || (!ClientStormState.storm()&&!ClientStormState.tornado())) return;
  ShaderProgram shader=VolumetricShader.get(); MatrixStack matrices=c.matrixStack(); if(shader==null||matrices==null) return;
  Vec3d camera=c.camera().getPos(); float time=(float)ClientStormState.ticks();
  matrices.push(); matrices.translate(-camera.x,-camera.y,-camera.z);
  RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); RenderSystem.enableCull(); RenderSystem.depthMask(false);
  if(ClientStormState.storm()) {
   Vec3d p=ClientStormState.stormPos();
   draw(shader,matrices,camera,p.add(0,57,0),96,46,76,time,0,1.0f,1.0f,.48f,.52f,.59f,.98f);
   draw(shader,matrices,camera,p.add(-42,12,4),7,38,43,time,2,1.15f,1.0f,.38f,.43f,.50f,.76f);
   draw(shader,matrices,camera,p.add(39,10,-8),7,36,39,time,2,1.18f,1.0f,.37f,.42f,.49f,.76f);
  }
  if(ClientStormState.tornado()) {
   Vec3d p=ClientStormState.tornadoPos();
   draw(shader,matrices,camera,p.add(0,36,0),13,37,13,time,1,1.22f,1.25f,.57f,.59f,.63f,.97f);
   draw(shader,matrices,camera,p.add(0,5.5,0),19,8,19,time,3,1.20f,1.15f,.38f,.36f,.33f,.88f);
  }
  RenderSystem.depthMask(true); RenderSystem.disableCull(); RenderSystem.disableBlend(); matrices.pop();
 }
 private static void draw(ShaderProgram s,MatrixStack m,Vec3d camera,Vec3d center,float hx,float hy,float hz,float time,int shape,float density,float detail,float r,float g,float b,float a) {
  set(s,"uTime",time); set(s,"uShape",shape); set(s,"uDensity",density); set(s,"uDetail",detail); set(s,"uWind",shape==1?.65f:.42f);
  set3(s,"uCamera",(float)camera.x,(float)camera.y,(float)camera.z); set3(s,"uCenter",(float)center.x,(float)center.y,(float)center.z); set3(s,"uHalfSize",hx,hy,hz); set4(s,"uColor",r,g,b,a);
  double[][] v={{-hx,-hy,-hz},{hx,-hy,-hz},{hx,hy,-hz},{-hx,hy,-hz},{-hx,-hy,hz},{hx,-hy,hz},{hx,hy,hz},{-hx,hy,hz}};
  Matrix4f mat=m.peek().getPositionMatrix(); BufferBuilder buf=Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS,VertexFormats.POSITION_TEXTURE_COLOR);
  for(int[] f:FACES) { vertex(buf,mat,center,v[f[0]],0,1); vertex(buf,mat,center,v[f[1]],1,1); vertex(buf,mat,center,v[f[2]],1,0); vertex(buf,mat,center,v[f[3]],0,0); }
  RenderSystem.setShader(()->s); BufferRenderer.drawWithGlobalProgram(buf.end());
 }
 private static void vertex(BufferBuilder b,Matrix4f m,Vec3d c,double[] o,float u,float v) {
  b.vertex(m,(float)(c.x+o[0]),(float)(c.y+o[1]),(float)(c.z+o[2])).texture(u,v).color(255,255,255,255);
 }
 private static void set(ShaderProgram s,String n,float v) { GlUniform u=s.getUniform(n); if(u!=null) u.set(v); }
 private static void set(ShaderProgram s,String n,int v) { GlUniform u=s.getUniform(n); if(u!=null) u.set(v); }
 private static void set3(ShaderProgram s,String n,float x,float y,float z) { GlUniform u=s.getUniform(n); if(u!=null) u.set(x,y,z); }
 private static void set4(ShaderProgram s,String n,float x,float y,float z,float w) { GlUniform u=s.getUniform(n); if(u!=null) u.set(x,y,z,w); }
}