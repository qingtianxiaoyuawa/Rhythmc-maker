package cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor;

import com.google.gson.*;
import cn.qingtianxiaoyu.rhythmcmaker.common.text.EffectGradient;

import java.util.*;

import static cn.qingtianxiaoyu.rhythmcmaker.common.effect.editor.EffectClips.*;

/**
 * Sealed drawing clip. Only editable geometry and frozen font runs are persisted in Maker.
 * Rendering and export share the same ordered, deterministic TextDisplay primitives.
 * Coordinates are blocks, with the judgement rectangle centred on (0, 0), +Y up.
 */
public final class CanvasPicture {
    private CanvasPicture() {}
    private static final Gson JSON = new Gson();
    public static final int LIMIT = 768, MAX_ITEMS = 256, MAX_POINTS = 16384;
    public static final String NAME = "自定义画面";
    // A single line break gives two zero-width lines: 1 x 20 background pixels
    // regardless of the resource pack. Colour resets keep the event nonempty.
    static final String PLANE = "&r\n&r";
    static final double PLANE_W = .025, PLANE_H = .50;
    public enum Kind {
        BRUSH("画笔"), LINE("直线"), RECT("矩形"), OVAL("椭圆"), TRIANGLE("三角形"), DIAMOND("菱形"), TEXT("文字");
        public final String label;
        Kind(String label) { this.label = label; }
        public boolean geometric() { return this != TEXT && this != LINE && this != BRUSH; }
    }
    public record Point(double x, double y) {
        public Point move(double dx, double dy) { return new Point(x + dx, y + dy); }
        public double distance(Point p) { return Math.hypot(p.x - x, p.y - y); }
    }
    public record Run(int x, int y, int w, int h) {}
    /** Empty runs indicate a native Minecraft glyph string. Other fonts need no target resource pack. */
    public record Glyphs(String font, String text, int width, int height, List<Run> runs) {
        public Glyphs { runs = List.copyOf(runs); }
        public boolean nativeText() { return runs.isEmpty(); }
    }
    /** The second colour and the direction of the ramp in object space. */
    public record Gradient(int end, double degrees) {
        public Gradient {
            if(!Double.isFinite(degrees))throw new IllegalArgumentException("渐变角度无效");
        }
        public int sample(int start,double at) {
            double t=Math.clamp(at,0,1);
            return (EffectGradient.mix(start>>>8,end>>>8,t)<<8) | (int)Math.round((start&255)*(1-t)+(end&255)*t);
        }
    }
    /** RGBA in 0xRRGGBBAA order. Old drawings omit gradient and aspect. */
    public record Item(Kind kind, List<Point> points, int rgba, double width, boolean fill, double turn,
                       Glyphs glyphs, Gradient gradient, Double aspect) {
        public Item {
            points = List.copyOf(points);
            if(aspect!=null && !(aspect>=.00001 && aspect<=100000))throw new IllegalArgumentException("宽高比例超出范围");
        }
        public Item(Kind kind,List<Point> points,int rgba,double width,boolean fill,double turn,Glyphs glyphs) {
            this(kind,points,rgba,width,fill,turn,glyphs,null,null);
        }
        public double stretch() { return aspect==null?1:aspect; }
        public Item move(double x, double y) {
            return new Item(kind, points.stream().map(p -> p.move(x, y)).toList(), rgba, width, fill, turn, glyphs,gradient,aspect);
        }
        public Item scale(double factor) { return resize(factor,factor); }
        public Item resize(double horizontal,double vertical) {
            if(!(horizontal>0 && vertical>0))throw new IllegalArgumentException("缩放比例必须为正");
            Point c=centre();
            double ratio=stretch()*horizontal/vertical;
            return new Item(kind, points.stream().map(p -> new Point(c.x + (p.x - c.x) * vertical,
                    c.y + (p.y - c.y) * vertical)).toList(), rgba, width * vertical, fill, turn, glyphs,
                    gradient,Math.abs(ratio-1)<1e-10?null:ratio);
        }
        public Point centre() {
            double x0 = Double.POSITIVE_INFINITY, y0 = x0, x1 = -x0, y1 = -y0;
            for (Point p : points) {
                x0 = Math.min(x0, p.x); y0 = Math.min(y0, p.y);
                x1 = Math.max(x1, p.x); y1 = Math.max(y1, p.y);
            }
            return new Point((x0 + x1) / 2, (y0 + y1) / 2);
        }
    }
    public record Quad(int owner, double x, double y, double w, double h, double radians, int rgba, String text) {
        public Point corner(int i) {
            double dx = ((i == 0 || i == 3) ? -.5 : .5) * w, dy = (i < 2 ? -.5 : .5) * h;
            double c = Math.cos(radians), s = Math.sin(radians);
            return new Point(x + dx * c - dy * s, y + dy * c + dx * s);
        }
        public boolean contains(double mx, double my, double margin) {
            double dx = mx - x, dy = my - y, c = Math.cos(radians), s = Math.sin(radians);
            return Math.abs(dx*c + dy*s) <= w*.5 + margin && Math.abs(dy*c - dx*s) <= h*.5 + margin;
        }
    }
    public record Bounds(double left, double bottom, double right, double top) {}
    public record Plan(List<Quad> quads, Bounds bounds) {}
    private record Source(int version, List<Item> items, int count, Bounds bounds) {}

    public static boolean is(JsonObject d) {
        return TextCompound.is(d) && TextCompound.info(d).has("canvas");
    }
    private static JsonObject source(JsonObject d) { return TextCompound.info(d).getAsJsonObject("canvas"); }
    public static int count(JsonObject d) { return source(d).get("count").getAsInt(); }
    public static Bounds bounds(JsonObject d) { return JSON.fromJson(source(d).get("bounds"), Bounds.class); }
    public static List<Item> items(JsonObject d) {
        try {
            JsonObject data = source(d);
            if (data.get("version").getAsInt() != 1) throw new IllegalArgumentException("画面版本无法识别");
            JsonArray items = data.getAsJsonArray("items");
            if (items.isEmpty() || items.size() > MAX_ITEMS) throw new IllegalArgumentException("画面图形数量无效");
            int points = 0, runs = 0;
            for (var el : items) {
                var item = el.getAsJsonObject();
                points += item.getAsJsonArray("points").size();
                if (item.has("glyphs")) runs += item.getAsJsonObject("glyphs").getAsJsonArray("runs").size();
                if (points > MAX_POINTS || runs > LIMIT) throw new IllegalArgumentException("画面数据超出容量");
            }
            return List.of(JSON.fromJson(items, Item[].class));
        } catch (IllegalArgumentException e) { throw e; }
        catch (RuntimeException bad) { throw new IllegalArgumentException("画面数据不完整", bad); }
    }
    public static JsonObject create(String title, double start, double length, int height, List<Item> items) {
        JsonObject d = TextCompound.shell(title, start, length, List.of(), new EffectEditorLayout());
        d.getAsJsonObject("properties").add("position", vector(0, height * .5, 0));
        TextCompound.freshIds(d);
        return replace(d, items);
    }
    /** Return a detached replacement. The caller can reject it without touching the timeline. */
    public static JsonObject replace(JsonObject original, List<Item> items) {
        JsonObject d = original.deepCopy();
        Plan plan = plan(items);
        TextCompound.info(d).add("canvas", JSON.toJsonTree(new Source(1, List.copyOf(items), plan.quads.size(), plan.bounds)));
        TextCompound.validate(d, 0);
        return d;
    }
    static void validate(JsonObject d, int ancestors) {
        if (ancestors != 0) throw new IllegalArgumentException("自定义画面只能放在主时间轴");
        if (!TextCompound.children(d).isEmpty() || !TextCompound.layout(d).positions.isEmpty()
                || !TextCompound.layout(d).tracks.isEmpty())
            throw new IllegalArgumentException("自定义画面不允许内部图层");
        var props = d.getAsJsonObject("properties");
        if (!props.has("id") || props.get("id").getAsString().isBlank()) throw new IllegalArgumentException("画面缺少标识");
        var plan = plan(items(d));
        if (count(d) != plan.quads.size() || !same(bounds(d), plan.bounds))
            throw new IllegalArgumentException("画面范围与图形不一致");
    }
    private static boolean same(Bounds a, Bounds b) {
        return a != null && Math.abs(a.left - b.left) < 1e-6 && Math.abs(a.bottom - b.bottom) < 1e-6
                && Math.abs(a.right - b.right) < 1e-6 && Math.abs(a.top - b.top) < 1e-6;
    }
    private static JsonArray vector(double x, double y, double z) {
        var v = new JsonArray(); v.add(x); v.add(y); v.add(z); return v;
    }

    public static double depth(int owner) { return .004 + owner * .0004; }

    private static final String ID_PREFIX = "RMCP_";
    public static boolean part(String id) {
        // Only recognize Maker-generated picture identifiers, never an arbitrary text display.
        if (id == null || !id.startsWith(ID_PREFIX + "T") || id.length() < 40 || id.length() > 42 || id.charAt(38) != '_')
            return false;
        for (int i = 6; i < 38; i++) if (Character.digit(id.charAt(i), 16) < 0) return false;
        for (int i = 39; i < id.length(); i++) if (!Character.isDigit(id.charAt(i))) return false;
        return true;
    }

    static List<JsonObject> leaves(JsonObject d) {
        String id = d.getAsJsonObject("properties").get("id").getAsString();
        var result = new ArrayList<JsonObject>(count(d));
        var objects=items(d);
        for (Quad q : plan(objects).quads) {
            var p = new JsonObject();
            p.addProperty("id", ID_PREFIX + id + "_" + result.size());
            // Vanilla adds one background pixel horizontally and vertically.
            boolean nativeText = q.text != null;
            double sx = nativeText ? q.h / .25 * objects.get(q.owner).stretch() : q.w / PLANE_W;
            double sy = nativeText ? q.h / .25 : q.h / PLANE_H;
            double dx = .0125 * sx, dy = q.h * .5, cos = Math.cos(q.radians), sin = Math.sin(q.radians);
            p.add("position", vector(q.x - cos * dx + sin * dy, q.y - sin * dx - cos * dy, depth(q.owner)));
            p.add("rotation", vector(0, 0, Math.toDegrees(q.radians)));
            p.add("scale", vector(sx, sy, 1));
            int rgba = q.rgba;
            var color = new JsonArray();
            for (int shift = 24; shift >= 0; shift -= 8) color.add(nativeText ? 0 : (rgba >>> shift) & 255);
            p.add("color", color);
            if (nativeText) {
                p.addProperty("text", String.format(Locale.ROOT, "<#%06x>", rgba >>> 8) + q.text);
                p.addProperty("targetOpacity", rgba & 255);
                p.addProperty("shadowed", false);
            } else p.addProperty("text", PLANE);
            var leaf = event(TextCompound.TEXT, 0, p);
            leaf.addProperty("span", span(d));
            leaf.addProperty("initialState", true);
            leaf.addProperty("degreeTransforms", true);
            leaf.add("frames", new JsonArray());
            result.add(leaf);
        }
        return result;
    }

    public static Plan plan(List<Item> items) {
        if (items.isEmpty()) throw new IllegalArgumentException("请先绘制内容");
        if (items.size() > MAX_ITEMS) throw new IllegalArgumentException("每幅画面最多 " + MAX_ITEMS + " 个对象");
        var quads = new ArrayList<Quad>();
        int total = 0;
        for (int i = 0; i < items.size(); i++) {
            Item a = items.get(i);
            int n = a.points.size();
            total += n;
            if (total > MAX_POINTS) throw new IllegalArgumentException("画笔采样点过多，请简化笔画");
            if (a.kind == null || n < 1 || (a.kind != Kind.BRUSH && n != (a.kind == Kind.TEXT ? 1 : 2))
                    || !(a.width > 0 && a.width <= 1024) || !Double.isFinite(a.turn)
                    || (a.kind == Kind.TEXT) != (a.glyphs != null))
                throw new IllegalArgumentException("图形参数无效");
            for (Point p : a.points) if (!(Math.abs(p.x) < 30_000_000 && Math.abs(p.y) < 30_000_000))
                throw new IllegalArgumentException("画面坐标超出游戏范围");
            var builder=new Builder(i,a,quads);
            builder.draw();
            builder.finish();
        }
        return new Plan(List.copyOf(quads), measure(quads, -1));
    }

    public static Bounds measure(List<Quad> quads, int owner) {
        double x0 = Double.POSITIVE_INFINITY, y0 = x0, x1 = -x0, y1 = -y0;
        for (Quad q : quads) if (owner < 0 || owner == q.owner) {
            double c = Math.abs(Math.cos(q.radians)), s = Math.abs(Math.sin(q.radians));
            double dx = .5 * (c * q.w + s * q.h), dy = .5 * (c * q.h + s * q.w);
            x0 = Math.min(x0, q.x - dx); y0 = Math.min(y0, q.y - dy);
            x1 = Math.max(x1, q.x + dx); y1 = Math.max(y1, q.y + dy);
        }
        if (x1 < x0) throw new IllegalArgumentException("空图形");
        return new Bounds(x0, y0, x1, y1);
    }

    /** Iterative Ramer–Douglas–Peucker. Do not recurse on long or adversarial freehand strokes. */
    public static List<Point> simplify(List<Point> input, double tolerance) {
        int n = input.size();
        if (n < 3) return List.copyOf(input);
        if (n > MAX_POINTS) throw new IllegalArgumentException("画笔采样点过多");
        var keep = new BitSet(n);
        keep.set(0); keep.set(n - 1);
        int[] stack = new int[n * 2];
        int top = 0;
        stack[top++] = 0; stack[top++] = n - 1;
        while (top > 0) {
            int end = stack[--top], start = stack[--top];
            Point a = input.get(start), b = input.get(end);
            double dx = b.x - a.x, dy = b.y - a.y, len = dx*dx + dy*dy;
            double best = tolerance * tolerance;
            int index = -1;
            for (int i = start + 1; i < end; i++) {
                Point p = input.get(i);
                double x = p.x - a.x, y = p.y - a.y;
                double t = len == 0 ? 0 : Math.clamp((dx*x + dy*y) / len, 0, 1);
                x -= dx*t; y -= dy*t;
                double dist = x*x + y*y;
                if (dist > best) { best = dist; index = i; }
            }
            if (index < 0) continue;
            keep.set(index);
            if (keep.cardinality() > LIMIT + 1) throw new IllegalArgumentException("笔画过于复杂，请提高简化程度");
            stack[top++] = start; stack[top++] = index;
            stack[top++] = index; stack[top++] = end;
        }
        return keep.stream().mapToObj(input::get).toList();
    }

    private static final class Builder {
        private final int owner;
        private final Item item;
        private final List<Quad> out;
        private final Point centre;
        private final double turn, cos, sin;
        Builder(int owner, Item item, List<Quad> out) {
            this.owner = owner; this.item = item; this.out = out;
            centre = item.centre();
            turn = Math.toRadians(item.turn % 360);
            cos = Math.cos(turn); sin = Math.sin(turn);
        }
        private final List<Quad> local=new ArrayList<>();
        private void quad(double x,double y,double w,double h,double angle,String text) {
            if(local.size()>=LIMIT)throw capacity();
            double stretch=item.stretch();
            double length=Math.hypot(Math.cos(angle)*stretch,Math.sin(angle));
            if(stretch!=1){
                x=centre.x+(x-centre.x)*stretch;
                w*=length;
                h*=stretch/length;
                angle=Math.atan2(Math.sin(angle),Math.cos(angle)*stretch);
            }
            local.add(new Quad(owner,x,y,w,h,angle,item.rgba,text));
        }
        private IllegalArgumentException capacity(){
            return new IllegalArgumentException("超过 "+LIMIT+" 个展示实体，请简化图形或选用原版字体");
        }
        private void emit(double x,double y,double w,double h,double angle,int color,String text){
            if(out.size()>=LIMIT)throw capacity();
            double dx=x-centre.x,dy=y-centre.y;
            out.add(new Quad(owner,centre.x+cos*dx-sin*dy,centre.y+sin*dx+cos*dy,
                    w,h,turn+angle,color,text));
        }
        // Split only along axes crossing a colour band. Thin strokes and glyph runs
        // spend far fewer entities than a uniform grid over the entire drawing.
        void finish(){
            Gradient ramp=item.gradient;
            if(ramp==null || ramp.end==item.rgba){
                for(Quad q:local)emit(q.x,q.y,q.w,q.h,q.radians,q.rgba,q.text);
                return;
            }
            double angle=Math.toRadians(ramp.degrees%360),gx=Math.cos(angle),gy=Math.sin(angle);
            double min=Double.POSITIVE_INFINITY,max=-min;
            for(Quad q:local){
                double mid=(q.x-centre.x)*gx+(q.y-centre.y)*gy;
                double half=(Math.abs(Math.cos(angle-q.radians))*q.w+Math.abs(Math.sin(angle-q.radians))*q.h)*.5;
                min=Math.min(min,mid-half);max=Math.max(max,mid+half);
            }
            double span=Math.max(1e-12,max-min);
            int bands=Math.clamp(420/Math.max(1,local.size()),2,28);
            for(Quad q:local){
                if(q.text!=null){
                    String text=EffectGradient.markup(q.text,List.of(new EffectGradient.Stop(0,item.rgba>>>8),
                            new EffectGradient.Stop(1,ramp.end>>>8)));
                    emit(q.x,q.y,q.w,q.h,q.radians,q.rgba,text);
                    continue;
                }
                double c=Math.cos(q.radians),s=Math.sin(q.radians);
                int nx=Math.max(1,(int)Math.round(bands*q.w*Math.abs(c*gx+s*gy)/span));
                int ny=Math.max(1,(int)Math.round(bands*q.h*Math.abs(-s*gx+c*gy)/span));
                double w=q.w/nx,h=q.h/ny;
                for(int row=0;row<ny;row++)for(int col=0;col<nx;col++){
                    double a=(col+.5)*w-q.w*.5,b=(row+.5)*h-q.h*.5;
                    double x=q.x+a*c-b*s,y=q.y+a*s+b*c;
                    double t=((x-centre.x)*gx+(y-centre.y)*gy-min)/span;
                    emit(x,y,w,h,q.radians,ramp.sample(item.rgba,t),null);
                }
            }
        }
        private void line(Point p, Point q, boolean join) {
            double l = p.distance(q);
            quad((p.x + q.x) * .5, (p.y + q.y) * .5, l < .00001 ? item.width : l + (join ? item.width * .36 : 0),
                    item.width, Math.atan2(q.y - p.y, q.x - p.x), null);
        }
        private void label() {
            Glyphs g = item.glyphs;
            if (g.font == null || g.font.length() > 128 || g.text == null || g.text.isBlank() || g.text.length() > 256
                    || g.width < 1 || g.width > 8192 || g.height < 1 || g.height > 256)
                throw new IllegalArgumentException("文字内容或字形无效");
            double u = item.width / g.height;
            if (g.nativeText()) {
                if (g.width > 200 || g.height != 10 || g.text.contains("\n"))
                    throw new IllegalArgumentException("原版文字超过单行宽度，请分成多个文字对象");
                quad(centre.x, centre.y, g.width * u, item.width, 0, g.text);
                return;
            }
            for (Run run : g.runs) {
                if (run.x < 0 || run.y < 0 || run.w <= 0 || run.h <= 0
                        || run.x > g.width - run.w || run.y > g.height - run.h)
                    throw new IllegalArgumentException("字形范围无效");
                quad(centre.x + (run.x + (run.w - g.width) * .5) * u,
                        centre.y - (run.y + (run.h - g.height) * .5) * u, run.w * u, run.h * u, 0, null);
            }
        }
        void draw() {
            Point a = item.points.getFirst(), b = item.points.getLast();
            double x = centre.x, y = centre.y;
            double w = Math.max(.001, Math.abs(b.x - a.x)), h = Math.max(.001, Math.abs(b.y - a.y));
            double t = item.width;
            switch (item.kind) {
                case TEXT -> label();
                case LINE -> line(a, b, false);
                case BRUSH -> {
                    if (item.points.size() == 1) line(a, a, false);
                    for (int j = 1; j < item.points.size(); j++)
                        line(item.points.get(j - 1), item.points.get(j), item.points.size() > 2);
                }
                case RECT -> {
                    if (item.fill) quad(x, y, w, h, 0, null);
                    else if (w <= t || h <= t) quad(x, y, w+t, h+t, 0, null);
                    else {
                        for (int side : new int[]{-1, 1}) {
                            quad(x, y + side*h*.5, w+t, t, 0, null);
                            quad(x + side*w*.5, y, t, h-t, 0, null);
                        }
                    }
                }
                case TRIANGLE, DIAMOND, OVAL -> {
                    if (item.fill) {
                        if(item.kind==Kind.DIAMOND && item.stretch()==1 && Math.abs(w-h)<1e-8){
                            quad(x,y,w/Math.sqrt(2),h/Math.sqrt(2),Math.PI/4,null);
                            return;
                        }
                        int rows = Math.clamp((int)Math.ceil(h * 36), 24, 64);
                        double step = h / rows;
                        for (int row = 0; row < rows; row++) {
                            double f = (row + .5) / rows, z = 2*f - 1;
                            double fraction = switch (item.kind) {
                                case TRIANGLE -> 1 - f;
                                case DIAMOND -> 1 - Math.abs(z);
                                default -> Math.sqrt(1 - z*z);
                            };
                            quad(x, y + z*h*.5, fraction * w, step, 0, null);
                        }
                        return;
                    }
                    int n = switch (item.kind) {
                        case TRIANGLE -> 3;
                        case DIAMOND -> 4;
                        default -> Math.clamp((int)Math.ceil(Math.PI * Math.sqrt(Math.max(w,h) / Math.max(.004, t*.2))), 12, 64);
                    };
                    Point first = new Point(x, y + h*.5), last = first;
                    for (int i = 1; i <= n; i++) {
                        double r = 2 * Math.PI * i / n;
                        Point p = i == n ? first : n == 3 ? new Point(x + (i == 1 ? -.5 : .5) * w, y - h*.5)
                                : new Point(x - Math.sin(r) * w*.5, y + Math.cos(r) * h*.5);
                        line(last, p, true);
                        last = p;
                    }
                }
            }
        }
    }
}
