package sonar.fluxnetworks;

import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import sonar.fluxnetworks.Protocol.*;

/** Compact layout uses a 302 x 222 minimum canvas, including navigation. */
public final class FluxScreen extends Screen {
    private static final int WHITE = 0xffeff6fa, MUTED = 0xff9bb3c4, PANEL = 0xff152330,
            LINE = 0xff344658, GREEN = 0xff71e3b2, AMBER = 0xffffbe76;
    private final Consumer<Action> send;
    private View view;
    private Meter meter;
    private int x, y, w, form, accent, flags, mode;
    private String query = "", feedback = "";
    private int flash;
    private EditBox name, password, limit, priority, color;
    private boolean confirm;
    private int member = -1;

    public FluxScreen(View initial, Consumer<Action> send) {
        super(Component.literal("Flux Networks"));
        this.send = send;
        view = initial;
    }

    public void update(View next) {
        if (next.session() != view.session()) return;
        if (next.feedback().equals("closed")) { onClose(); return; }
        if (next.tab() != view.tab()) query = "";
        if (next.network() != view.network()) meter = null;
        view = next;
        feedback = view.feedback();
        flash = 55;
        member = -1;
        confirm = false;
        rebuildWidgets();
    }

    public void update(Meter m) { if (m.session() == view.session()) meter = m; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        if (minecraft.getConnection() != null) request(Op.CLOSE, 0, "", "", 0, 0, 0);
    }
    @Override public void tick() { if (flash > 0) flash--; }

    private static String tr(String key) { return Component.translatable("flux." + key).getString(); }
    private static String block(String id) { return Component.translatable("block.fluxnetworks." + id).getString(); }
    private static String tab(Tab t) { return tr(t.name().toLowerCase(Locale.ROOT)); }
    private void request(Op op, int id, String text, String secret, int arg, long value, int options) {
        send.accept(new Action(view.session(), op, id, text, secret, arg, value, options));
    }
    private void simple(Op op, int arg) { request(op, view.network(), "", "", arg, 0, flags); }

    @Override protected void init() {
        w = Math.min(402, width - 10);
        x = (width - w) / 2;
        y = (height - 222) / 2;
        form = w - 99;
        accent = 0xff000000 | view.color();
        flags = view.flags();
        mode = view.tab() == Tab.CREATE ? 0 : view.mode();
        for (Tab t : Tab.values()) {
            var btn = button(-80, 2 + t.ordinal()*21, 74, tab(t), () -> simple(Op.TAB,t.ordinal()));
            btn.selected = view.tab() == t;
            btn.active = switch (t) {
                case HOME -> !view.kind().isEmpty();
                case NETWORKS, CREATE -> true;
                case EDIT -> view.role() >= Networks.ADMIN;
                default -> view.network() != 0;
            };
        }
        button(form-12, -26, 18, "×", this::onClose);
        switch (view.tab()) {
            case HOME -> home();
            case CREATE, EDIT -> editor();
            case NETWORKS, DEVICES, MEMBERS -> list();
            case WIRELESS -> wireless();
            case STATS -> {}
        }
    }

    private void home() {
        if (view.kind().isEmpty()) return;
        name = field(0, 40, form, view.name(), "name", 48);
        limit = field(0, 76, form*2/3-2, Long.toString(view.limit()), "limit", 19);
        priority = field(form*2/3+2, 76, form/3-2, Integer.toString(view.priority()), "priority", 5);
        toggle(0,99,form/2-2,1,"unlimited");
        toggle(form/2+2,99,form/2-2,2,"surge");
        toggle(0,121,form,4,"chunks").active = (flags & 8) != 0 && view.network() != 0;
        button(0,146,form/2-2,tr("disconnect"), () -> simple(Op.DISCONNECT,0)).active = view.network() != 0;
        button(form/2+2,146,form/2-2,tr("apply"), () -> {
            try {
                request(Op.SAVE, view.network(), name.getValue(), "", Integer.parseInt(priority.getValue()),
                        Long.parseLong(limit.getValue()), flags);
            } catch (NumberFormatException e) { invalid(); }
        }).selected = true;
    }

    private void invalid() { flash = 55; feedback = "invalid"; }
    private void editor() {
        boolean create = view.tab() == Tab.CREATE;
        name = field(0, 14, form, create ? "" : view.title(), "network_name", 48);
        color = field(0, 51, 62, String.format(Locale.ROOT, "%06X", view.color()), "color", 6);
        int[] colors = {0x50cfe9,0x68db99,0xffb24b,0xf56474,0xba91ff,0xe2eef4};
        int step = (form - 65) / colors.length;
        for (int i=0; i<colors.length; i++) {
            int rgb = colors[i];
            button(66+i*step,51,step-2,"",() -> color.setValue(String.format(Locale.ROOT,"%06X",rgb))).swatch = 0xff000000 | rgb;
        }
        var security = button(0,77,form,tr("security")+"  /  "+tr("mode"+mode), () -> {});
        security.action = () -> {
            mode = (mode+1)%3;
            security.setMessage(Component.literal(tr("security")+"  /  "+tr("mode"+mode)));
            password.visible = mode == Networks.PASSWORD;
        };
        password = secret(0,100,form);
        password.visible = mode == Networks.PASSWORD;
        int half = create ? 0 : form/2+2;
        button(half,146,form-half,tr(create?"create":"apply"), () -> {
            try {
                if (color.getValue().length() != 6 || name.getValue().isBlank()) { invalid(); return; }
                int rgb = Integer.parseInt(color.getValue(),16);
                request(create?Op.CREATE:Op.EDIT, view.network(), name.getValue(), mode==1?password.getValue():"",
                        mode,0,rgb);
            } catch (NumberFormatException ex) { invalid(); }
        }).selected = true;
        if (!create) {
            var delete = button(0,146,half-4,tr("delete"), () -> {});
            delete.active = view.role() == Networks.OWNER;
            delete.action = () -> {
                if (confirm) simple(Op.DELETE,0);
                else { confirm = true; delete.setMessage(Component.literal(tr("confirm"))); }
            };
        }
    }

    private void wireless() {
        flags = view.wireless();
        String[] keys = {"main","off","hotbar","inventory","armor","curios"};
        for (int i=0; i<6; i++) toggle(i%2*(form/2+2),28+(i/2)*29,form/2-2,1<<i,keys[i]);
        button(0,146,form,tr("apply"), () -> simple(Op.WIRELESS,0)).selected = true;
    }

    private Control toggle(int dx,int dy,int width,int bit,String key) {
        var btn = button(dx,dy,width,tr(key), () -> {});
        btn.selected = (flags & bit) != 0;
        btn.check = true;
        btn.action = () -> { flags ^= bit; btn.selected = (flags & bit) != 0; };
        btn.setTooltip(Tooltip.create(Component.literal(tr("hint_"+key))));
        return btn;
    }

    private void list() {
        boolean manage = view.tab() == Tab.MEMBERS;
        name = field(0,1,form-59, query,manage?"player":"search",48);
        button(form-55,1,55,tr(manage?"add":"find"), () -> {
            if (manage) request(Op.MEMBER,-1,name.getValue(),"",Networks.USER,0,0);
            else { query = name.getValue(); filter(0); }
        }).active = !manage || view.role() >= Networks.ADMIN;
        if (view.tab()==Tab.NETWORKS) password = secret(0,143,form);
        int i=0;
        for (Row row : view.rows()) {
            String label = row.title();
            String suffix = row.detail();
            if (view.tab()==Tab.NETWORKS) suffix += "  "+tr("mode"+row.status());
            else if (manage) suffix = tr("role"+row.status());
            else {
                for (Kind kind : Kind.values()) if (kind.id.equals(label)) label = block(kind.id);
                if (row.status()==0) suffix = tr("offline")+"  "+suffix;
            }
            var btn = button(0,24+19*i++,form,label,() -> {
                if (manage) { member = row.id(); confirm = false; rebuildWidgets(); }
                else request(view.tab()==Tab.NETWORKS ? Op.SELECT : Op.DEVICE, row.id(), "",
                        view.tab()==Tab.NETWORKS ? password.getValue() : "",0,0,0);
            });
            btn.detail = suffix;
            btn.dot = 0xff000000 | row.color();
            btn.selected = member == row.id();
            btn.setTooltip(Tooltip.create(Component.literal(label+"  "+suffix)));
        }
        button(0,122,23,"<",() -> filter(view.page()-1)).active = view.page()>0;
        button(form-23,122,23,">",() -> filter(view.page()+1)).active = (view.page()+1)*Protocol.ROWS < view.total();
        if (manage && view.role() >= Networks.ADMIN && member >= 0) {
            for (int role=0;role<4;role++) {
                int next = role;
                var control = button(role*(form/4),145,form/4-2,tr("role"+role), () -> {});
                control.active = next < Networks.ADMIN || view.role()==Networks.OWNER;
                control.action = () -> {
                    if (next == Networks.OWNER && !confirm) {
                        control.setMessage(Component.literal(tr("confirm"))); confirm = true;
                    } else request(Op.MEMBER,member,"","",next,0,0);
                };
            }
        }
    }

    private void filter(int page) { request(Op.FILTER,0,query,"",page,0,0); }

    private EditBox field(int dx,int dy,int width,String value,String hint,int max) {
        var box = new EditBox(font,x+89+dx,y+33+dy,width,18,Component.literal(tr(hint)));
        box.setMaxLength(max);
        box.setValue(value);
        box.setHint(Component.literal(tr(hint)));
        box.setTooltip(Tooltip.create(Component.literal(tr(hint))));
        return addRenderableWidget(box);
    }
    private EditBox secret(int dx,int dy,int width) {
        var field = field(dx,dy,width,"","password",64);
        field.addFormatter((s,i) -> Component.literal("*".repeat(s.length())).getVisualOrderText());
        return field;
    }

    private Control button(int dx,int dy,int width,String text,Runnable action) {
        return addRenderableWidget(new Control(x+89+dx,y+33+dy,width,text,action));
    }

    private final class Control extends Button {
        private Runnable action;
        private boolean selected, check;
        private int swatch, dot;
        private String detail = "";
        Control(int x,int y,int width,String text,Runnable action) {
            super(x,y,width,17,Component.literal(text),btn -> ((Control)btn).action.run(),DEFAULT_NARRATION);
            this.action = action;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float a) {
            int l=getX(), top=getY(), right=l+getWidth();
            boolean hover = isHoveredOrFocused() && active;
            g.fill(l,top,right,top+17,swatch!=0?swatch:hover?0xff355169:selected?0xff244259:0xff1c2e3f);
            if (selected) g.fill(l,top,l+2,top+17,accent);
            if (hover) g.outline(l,top,getWidth(),17,WHITE);
            String text = (check?(selected?"[+] ":"[-] "):"")+getMessage().getString();
            int c = active?(selected?GREEN:WHITE):0xff6a7d8e;
            if (dot!=0) {
                g.fill(l+5,top+6,l+10,top+11,dot);
                String end = font.plainSubstrByWidth(detail,getWidth()*3/5);
                int offset = right-font.width(end)-5;
                g.text(font,end,offset,top+5,MUTED,false);
                g.text(font,font.plainSubstrByWidth(text,offset-l-16),l+14,top+5,c,false);
            } else {
                text = font.plainSubstrByWidth(text,getWidth()-5);
                g.text(font,text,l+(getWidth()-font.width(text))/2,top+5,c,false);
            }
        }
    }

    private String fe(long value) {
        double n = value; int unit = 0;
        while (Math.abs(n)>=1000 && unit<6) { n/=1000; unit++; }
        return unit == 0 ? value+" FE" : String.format(Locale.ROOT, "%.2f %cFE", n, " kMGTPE".charAt(unit));
    }

    private void line(GuiGraphicsExtractor g,int dx,int dy,String text,int color) {
        g.text(font,font.plainSubstrByWidth(text,form-dx),x+89+dx,y+33+dy,color,false);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float a) {
        g.fill(x-2,y-2,x+w+2,y+224,0x99101921);
        g.fill(x,y,x+w,y+222,0xff0d1823);
        g.fill(x+84,y+29,x+w-5,y+201,PANEL);
        g.fill(x,y,x+w,y+2,accent);
        for(int i=0;i<3;i++) g.fill(x+10+4*i,y+10+i*2,x+13+4*i,y+21-i*2,accent);
        g.text(font,"FLUX",x+27,y+11,WHITE,false);
        g.text(font,tab(view.tab()),x+89,y+11,WHITE,false);
        String net = font.plainSubstrByWidth(view.network()==0?tr("unlinked"):view.title()+"  #"+view.network(),w-200);
        g.text(font,net,x+w-28-font.width(net),y+11,MUTED,false);
        switch (view.tab()) {
            case HOME -> {
                line(g,0,3,view.kind().isEmpty()?tr("unlinked"):block(view.kind()),WHITE);
                line(g,0,17,meter==null?tr("unlinked"):fe(meter.flow())+"/t   /   "+fe(meter.energy()),GREEN);
                line(g,0,30,tr("name"),MUTED);
                line(g,0,65,tr("limit"),MUTED);
                line(g,form*2/3+2,65,tr("priority"),MUTED);
            }
            case CREATE, EDIT -> {
                line(g,0,2,tr("network_name"),MUTED);
                line(g,0,39,tr("color"),MUTED);
                line(g,0,127,tr("help"+mode),MUTED);
            }
            case NETWORKS, DEVICES, MEMBERS -> {
                if (view.rows().isEmpty()) line(g,4,63,tr("empty"),MUTED);
                g.centeredText(font,(view.page()+1)+" / "+Math.max(1,(view.total()+4)/5),x+89+form/2,y+160,MUTED);
            }
            case WIRELESS -> {
                line(g,0,6,tr("charge_hint"),WHITE);
                line(g,0,120,tr("charge_off"),MUTED);
            }
            case STATS -> { if (meter!=null) stats(g); }
        }
        String hint = view.network()==0?"start":"connected";
        if (meter!=null && view.network()!=0) {
            if (meter.capacity()>0 && meter.stored()>=meter.capacity()) hint="full";
            else if (meter.input()==0 && meter.buffer()==0 && meter.stored()==0) hint="no_energy";
            else if (meter.output()==0) hint="no_load";
        }
        boolean alert = flash>0 && !feedback.isEmpty();
        g.text(font,font.plainSubstrByWidth(tr(alert?feedback:hint),w-16),x+9,y+208,
                alert?feedback.equals("saved")?GREEN:AMBER:MUTED,false);
        super.extractRenderState(g,mx,my,a);
    }

    private void stats(GuiGraphicsExtractor g) {
        line(g,0,3,tr("input"),MUTED); line(g,form/2,3,tr("output"),MUTED);
        line(g,0,16,fe(meter.input())+"/t",GREEN); line(g,form/2,16,fe(meter.output())+"/t",AMBER);
        int l=x+89, top=y+66;
        g.fill(l,top,l+form,top+53,0xff0d1b28);
        for (int i=1;i<=3;i++) g.fill(l,top+i*13,l+form,top+i*13+1,LINE);
        long[] h = meter.history();
        long max=0;
        for (long v:h) max=Math.max(v,max);
        for(int i=0;i<h.length;i++) {
            int bar=(int)(h[i]*47.0/Math.max(1,max));
            g.fill(l+i*form/h.length,top+51-bar,l+(i+1)*form/h.length-1,top+52,accent);
        }
        line(g,0,91,tr("peak")+"   "+fe(max)+"/t",MUTED);
        line(g,0,107,tr("storage")+"   "+fe(meter.stored())+" / "+fe(meter.capacity()),WHITE);
        g.fill(l,y+153,l+form,y+159,LINE);
        g.fill(l,y+153,l+(int)(form*Math.min(1,meter.stored()/(double)Math.max(1,meter.capacity()))),y+159,GREEN);
        line(g,0,134,tr("buffer")+"   "+fe(meter.buffer()),MUTED);
        line(g,0,151,tr("devices")+"   "+meter.count()+"     /     "+meter.micros()+" µs/t",MUTED);
    }
}
