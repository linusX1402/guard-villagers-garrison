import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import javax.imageio.ImageIO;

/**
 * Renders a Minecraft block model (cuboid elements) as an isometric inventory-style icon.
 * Repo mode (run from the repo root, no arguments): java tools/logo/BlockIconRenderer.java
 * writes docs/assets/logo.png (512x512) and src/main/resources/icon.png (128x128) from the Garrison Board model.
 * Custom: java tools/logo/BlockIconRenderer.java <model.json> <texturesDir> <outPng> <size> [pitch=30] [yaw=135]
 * Texture refs are resolved as "<namespace>:block/<name>" -> <texturesDir>/<name>.png
 */
public class BlockIconRenderer {
    static String src;

    // ---- minimal JSON ----
    static int pos;
    static Object parse() { ws(); char c = src.charAt(pos);
        if (c=='{') { pos++; Map<String,Object> m=new LinkedHashMap<>(); ws(); if (src.charAt(pos)=='}'){pos++;return m;}
            while(true){ ws(); String k=(String)parse(); ws(); pos++; m.put(k,parse()); ws(); if(src.charAt(pos++)=='}')return m; } }
        if (c=='[') { pos++; List<Object> l=new ArrayList<>(); ws(); if (src.charAt(pos)==']'){pos++;return l;}
            while(true){ l.add(parse()); ws(); if(src.charAt(pos++)==']')return l; } }
        if (c=='"') { int e=src.indexOf('"',pos+1); String s=src.substring(pos+1,e); pos=e+1; return s; }
        int s=pos; while(pos<src.length() && "-+.eE0123456789".indexOf(src.charAt(pos))>=0) pos++;
        if (pos==s) { // true/false/null
            while(Character.isLetter(src.charAt(pos))) pos++; return null; }
        return Double.parseDouble(src.substring(s,pos)); }
    static void ws(){ while(Character.isWhitespace(src.charAt(pos))) pos++; }
    @SuppressWarnings("unchecked") static Map<String,Object> M(Object o){return (Map<String,Object>)o;}
    @SuppressWarnings("unchecked") static List<Object> L(Object o){return (List<Object>)o;}
    static double[] arr(Object o){ List<Object> l=L(o); double[] d=new double[l.size()]; for(int i=0;i<d.length;i++) d[i]=(Double)l.get(i); return d; }

    // ---- math ----
    static double[] rotAxis(double[] p, double[] o, String axis, double deg) {
        double a=Math.toRadians(deg), c=Math.cos(a), s=Math.sin(a);
        double x=p[0]-o[0], y=p[1]-o[1], z=p[2]-o[2], nx=x, ny=y, nz=z;
        switch(axis){ case "x": ny=y*c-z*s; nz=y*s+z*c; break;
                      case "y": nx=x*c+z*s; nz=-x*s+z*c; break;
                      default:  nx=x*c-y*s; ny=x*s+y*c; }
        return new double[]{nx+o[0],ny+o[1],nz+o[2]};
    }
    static double[] view(double[] p, double pitch, double yaw) { // Y first, then X, about block centre
        double[] c={8,8,8};
        double[] q=rotAxis(p,c,"y",yaw); return rotAxis(q,c,"x",pitch);
    }
    static double[] dirVec(double[] n,double pitch,double yaw){ double[] o={0,0,0}; double[] q=rotAxis(n,o,"y",yaw); return rotAxis(q,o,"x",pitch);}

    record Face(double[][] P /*O,U,V corners: O,O+U,O+V as 3 points (model space, pre-view)*/, double[] uv, BufferedImage tex, double shade) {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            String res = "src/main/resources/";
            String model = res + "assets/guardvillagersgarrison/models/block/garrison_board.json";
            String tex = res + "assets/guardvillagersgarrison/textures/block";
            render(new String[]{model, tex, "docs/assets/logo.png", "512"});
            render(new String[]{model, tex, res + "icon.png", "128"});
        } else render(args);
    }

    static void render(String[] a) throws Exception {
        src = Files.readString(Path.of(a[0])); pos=0;
        Map<String,Object> model = M(parse());
        Path texDir = Path.of(a[1]); int size = Integer.parseInt(a[3]);
        double pitch = a.length>4?Double.parseDouble(a[4]):30, yaw = a.length>5?Double.parseDouble(a[5]):135;
        Map<String,Object> texMap = M(model.get("textures"));
        Map<String,BufferedImage> cache = new HashMap<>();
        List<double[][]> quads = new ArrayList<>(); List<Face> faces = new ArrayList<>();

        double minX=1e9,maxX=-1e9,minY=1e9,maxY=-1e9;
        String[] names={"north","south","west","east","up","down"};
        double[][] normals={{0,0,-1},{0,0,1},{-1,0,0},{1,0,0},{0,1,0},{0,-1,0}};
        double[] shades={0.8,0.8,0.6,0.6,1.0,0.5};
        for (Object eo : L(model.get("elements"))) {
            Map<String,Object> e = M(eo); double[] f=arr(e.get("from")), t=arr(e.get("to"));
            Map<String,Object> rot = e.get("rotation")==null?null:M(e.get("rotation"));
            for (int i=0;i<6;i++) {
                Object fo = M(e.get("faces")).get(names[i]); if (fo==null) continue;
                Map<String,Object> fm = M(fo);
                double x1=f[0],y1=f[1],z1=f[2],x2=t[0],y2=t[1],z2=t[2];
                double[] O,U,V; // origin, u-end, v-end (absolute points)
                switch(names[i]) {
                    case "north": O=new double[]{x2,y2,z1}; U=new double[]{x1,y2,z1}; V=new double[]{x2,y1,z1}; break;
                    case "south": O=new double[]{x1,y2,z2}; U=new double[]{x2,y2,z2}; V=new double[]{x1,y1,z2}; break;
                    case "west":  O=new double[]{x1,y2,z1}; U=new double[]{x1,y2,z2}; V=new double[]{x1,y1,z1}; break;
                    case "east":  O=new double[]{x2,y2,z2}; U=new double[]{x2,y2,z1}; V=new double[]{x2,y1,z2}; break;
                    case "up":    O=new double[]{x1,y2,z1}; U=new double[]{x2,y2,z1}; V=new double[]{x1,y2,z2}; break;
                    default:      O=new double[]{x1,y1,z2}; U=new double[]{x2,y1,z2}; V=new double[]{x1,y1,z1}; break;
                }
                double[][] P={O,U,V};
                if (rot!=null) { double[] org=arr(rot.get("origin")); String ax=(String)rot.get("axis"); double ang=(Double)rot.get("angle");
                    for (int k=0;k<3;k++) P[k]=rotAxis(P[k],org,ax,ang); }
                double[] n = normals[i];
                if (rot!=null) n = rotAxis(n,new double[]{0,0,0},(String)rot.get("axis"),(Double)rot.get("angle"));
                double[] vn = dirVec(n,pitch,yaw);
                if (vn[2] <= 1e-6) continue; // back-facing
                double[][] V3=new double[3][]; for(int k=0;k<3;k++) V3[k]=view(P[k],pitch,yaw);
                // bounds incl. 4th corner
                double[] c4={V3[1][0]+V3[2][0]-V3[0][0], V3[1][1]+V3[2][1]-V3[0][1]};
                for (double[] p: new double[][]{V3[0],V3[1],V3[2],{c4[0],c4[1]}}) { minX=Math.min(minX,p[0]);maxX=Math.max(maxX,p[0]);minY=Math.min(minY,p[1]);maxY=Math.max(maxY,p[1]); }
                String ref=(String)fm.get("texture"); while(ref.startsWith("#")) ref=(String)texMap.get(ref.substring(1));
                String nm=ref.substring(ref.lastIndexOf('/')+1);
                BufferedImage img=cache.computeIfAbsent(nm,k->{try{return ImageIO.read(texDir.resolve(k+".png").toFile());}catch(Exception ex){throw new RuntimeException(ex);}});
                double[] uv = fm.get("uv")==null?new double[]{0,0,16,16}:arr(fm.get("uv"));
                faces.add(new Face(V3, uv, img, shades[i]));
            }
        }
        double scale = size*0.9/Math.max(maxX-minX,maxY-minY);
        double cx=(minX+maxX)/2, cy=(minY+maxY)/2;
        BufferedImage out=new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
        double[] depth=new double[size*size]; Arrays.fill(depth,-1e18);
        for (Face fc : faces) {
            double[][] P=fc.P;
            double[] o={ (P[0][0]-cx)*scale+size/2.0, size/2.0-(P[0][1]-cy)*scale, P[0][2] };
            double[] u={ (P[1][0]-P[0][0])*scale, -(P[1][1]-P[0][1])*scale, P[1][2]-P[0][2] };
            double[] v={ (P[2][0]-P[0][0])*scale, -(P[2][1]-P[0][1])*scale, P[2][2]-P[0][2] };
            double det=u[0]*v[1]-u[1]*v[0]; if (Math.abs(det)<1e-9) continue;
            double[] xs={o[0],o[0]+u[0],o[0]+v[0],o[0]+u[0]+v[0]}, ys={o[1],o[1]+u[1],o[1]+v[1],o[1]+u[1]+v[1]};
            int x0=(int)Math.floor(Arrays.stream(xs).min().getAsDouble()), x1=(int)Math.ceil(Arrays.stream(xs).max().getAsDouble());
            int y0=(int)Math.floor(Arrays.stream(ys).min().getAsDouble()), y1=(int)Math.ceil(Arrays.stream(ys).max().getAsDouble());
            int tw=fc.tex.getWidth(), th=fc.tex.getHeight();
            for (int py=Math.max(0,y0); py<Math.min(size,y1+1); py++) for (int px=Math.max(0,x0); px<Math.min(size,x1+1); px++) {
                double dx=px+0.5-o[0], dy=py+0.5-o[1];
                double s=(dx*v[1]-dy*v[0])/det, t=(u[0]*dy-u[1]*dx)/det;
                if (s<0||s>=1||t<0||t>=1) continue;
                double z=o[2]+s*u[2]+t*v[2]; if (z<=depth[py*size+px]) continue;
                double[] uv=fc.uv; double tu=(uv[0]+(uv[2]-uv[0])*s)/16*tw, tv=(uv[1]+(uv[3]-uv[1])*t)/16*th;
                int ix=Math.min(tw-1,Math.max(0,(int)Math.floor(tu))), iy=Math.min(th-1,Math.max(0,(int)Math.floor(tv)));
                int argb=fc.tex.getRGB(ix,iy); if ((argb>>>24)<128) continue;
                int r=(int)((argb>>16&255)*fc.shade), g=(int)((argb>>8&255)*fc.shade), b=(int)((argb&255)*fc.shade);
                out.setRGB(px,py,0xFF000000|r<<16|g<<8|b); depth[py*size+px]=z;
            }
        }
        ImageIO.write(out,"png",new File(a[2]));
        System.out.println("faces="+faces.size()+" scale="+scale);
    }
}
