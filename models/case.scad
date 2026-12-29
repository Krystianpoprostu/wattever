// Bike monitor v3 - goly e-papier 3,97" + XIAO ESP32-S3 Plus + sterownik Seeed 43x26
// Osie: X w prawo PATRZAC OD TYLU, Y do gory, Z od przodu (0) do tylu.
// Eksport:  openscad -D 'part="przod"' -o przod.stl case.scad
use <garmin_cleat.scad>   // CC BY-SA 4.0, VoltageSolutions/ControllerCyclingMounts
part = "zlozenie";
$fn = 48;
e = 0.01;

// ---- WYMIARY DO POPRAWIENIA PO ZMIERZENIU CZESCI ----
sock = 4.5;          // wysokosc gniazd na sterowniku (nad plytka)
drv_t = 1.2;         // grubosc plytki sterownika
gps = [18, 18, 8.2]; // Sequre M10-182
aku = [37, 59, 9.5]; // akumulator 2200 mAh
ins = 2.1;           // otwor pod gwint M2,5 ciety w wydruku (M3: 2.5)
// ------------------------------------------------------
wall = 2.2;  IW = 57.2;  W = IW + 2*wall;
ft = 2.4;  lt = 2.0;  R = 8;
// ekran 3,97": szklo 56,24 x 96,62 x 0,92; obraz 51,84 x 86,40; tasma na dole
dw = 56.24; dl = 96.62; dth = 0.92; dy = wall + 1.8;
aw = 51.84; al = 86.4; ay = dy + dl - 2.2 - al;
pane_w = 55.2; pane_l = 91; pane_t = 1.1;
top0 = dy + dl + 1.3;
L = top0 + gps[1] + 0.7 + wall;
// plyta nosna, sterownik, XIAO
cz = 4.2; ct = 1.0;
drx = [-27.0, 16.0]; dry = [12.7, 38.7]; dz = cz + ct + 0.3;
xz = dz + drv_t + sock;          // spod plytki XIAO
usb_y = (dry[0]+dry[1])/2; usb_z = xz + 1.0 + 1.6;
zi = xz + 1.0 + 3.2 + 0.5;  H = zi + lt;
drh = [[14.0, dry[0]+1.9], [-3.5, dry[0]+1.9], [14.0, dry[1]-1.9], [-3.5, dry[1]-1.9]];
akx = -26.7; aky = 41.2; akz = cz + ct + 0.1;
// przyciski w dolnej sciance
bx = [-12.7, 0, 12.7]; bz = 10.6; cap = [10, 6];
lidlow = [[-25.2, 5.7], [25.2, 5.7]];
lidtop = [[-25.2, L-5.7], [25.2, L-5.7]];
lidpts = concat(lidlow, lidtop);
carpts = [[-14.5, top0+4], [14.5, top0+4]];
snaps = [[-1,52],[-1,88],[1,52],[1,88]];
cl_c = [0, 60];      // srodek zaczepu Garmin
bmp_c = [20, 84];

module rr(w, l, r) { translate([-w/2+r, r]) offset(r) square([w-2*r, l-2*r]); }
module slab(x, y, z) { translate([x[0], y[0], z[0]]) cube([x[1]-x[0], y[1]-y[0], z[1]-z[0]]); }
module capshape(d=0) { offset(2.2+d) square([cap[0]-4.4, cap[1]-4.4], center=true); }
module naY(y) { translate([0, y, bz]) rotate([90,0,0]) children(); }   // +z lokalne = -Y (na zewnatrz)
module inner(d=0) { translate([0, wall+d, 0]) rr(IW-2*d, L-2*wall-2*d, R-wall-d); }
module usb_plug_pocket() translate([-W/2+1.1, usb_y, usb_z]) rotate([90,0,-90]) linear_extrude(3)
  offset(3) square([6.8, 1.2], center=true);

// ---------- 1. PRZOD ----------
// podciecie 40 st. pod elementami wiszacymi nad ekranem (druk bez podpor)
module skos() for (s=[-1,1]) rotate([90,0,0]) translate([0,0,-40]) linear_extrude(60)
  polygon([[0,-1],[s*28.61,-1],[s*28.61,4.4],[s*16.6,4.4+12*0.85],[0,4.4+12*0.85]]);
module przod() difference() {
  union() {
    difference() {
      hull() { translate([0,1.2,0]) linear_extrude(e) rr(W-2.4, L-2.4, R-1.2);
               translate([0,0,1.2]) linear_extrude(zi-1.2) rr(W, L, R); }
      translate([0,0,ft]) linear_extrude(H) inner();
    }
    intersection() {
      translate([0,0,0.5]) linear_extrude(zi-0.5) translate([0,0.5]) rr(W-1, L-1, R-0.5);
      union() {
        for (p = lidtop) translate([p[0], p[1], ft-e]) cylinder(d=6.8, h=zi-1.6-ft);
        difference() {
          union() {
            for (p = lidlow) translate([p[0], p[1], 4]) cylinder(d=6.8, h=zi-1.6-4);
            for (s=[-1,1]) slab(s>0 ? [18.1, 29.1] : [-29.1, -18.1], [10.6, 12.4], [4, zi]);   // zapadka docisku
          }
          skos();
        }
        for (p = carpts) translate([p[0], p[1], ft-e]) cylinder(d=6, h=cz-ft);
        slab([-24, 24], [dy+dl+0.3, dy+dl+1.1], [ft-e, 3.6]);                  // gorny opor ekranu
        for (s=[-1,1]) slab(s>0 ? [gps[0]/2+0.3, gps[0]/2+1.1] : [-gps[0]/2-1.1, -gps[0]/2-0.3], [top0+0.5, L-wall+e], [ft-e, 6]);
      }
    }
  }
  slab([-dw/2-0.25, dw/2+0.25], [dy-0.25, dy+8], [ft, 4.0]);             // proste rogi szkla
  translate([0, ay-0.6, -1]) linear_extrude(ft+2) rr(aw+1.2, al+1.2, 1.2);
  translate([0, ay+al/2-pane_l/2-0.2, -e]) linear_extrude(pane_t) rr(pane_w+0.4, pane_l+0.4, 2);
  for (x = bx) naY(wall+1) translate([x,0,0]) linear_extrude(5) capshape(0.25);
  slab([-W/2-1, -IW/2+1], [usb_y-4.95, usb_y+4.95], [usb_z-1.9, H]);
  usb_plug_pocket();
  for (q=snaps) translate([q[0]*(IW/2), q[1], zi-1.8]) rotate([90,0,0]) cylinder(d=1.3, h=8.4, center=true, $fn=16);
  for (p = lidpts) translate([p[0], p[1], zi-9.5]) cylinder(d=ins, h=12);
  for (p = carpts) translate([p[0], p[1], 1.0]) cylinder(d=2.1, h=6);
}

// ---------- 2. TYL ----------
module tyl() difference() {
  union() {
    hull() { translate([0,0,zi]) linear_extrude(lt-1.2) rr(W, L, R);
             translate([0,1.2,H-e]) linear_extrude(e) rr(W-2.4, L-2.4, R-1.2); }
    difference() {
      translate([0,0,zi-3]) linear_extrude(3+e) difference() { inner(0.15); inner(1.45); }
      for (p = lidpts) translate([p[0], p[1], zi-4]) cylinder(d=7.4, h=4);
      slab([-IW/2-1, -IW/2+3], [usb_y-7, usb_y+7], [zi-4, zi]);
      slab([-22, 22], [0, 8], [zi-4, zi]);                         // przyciski
      for (s=[-1,1]) slab(s>0 ? [17, 30] : [-30, -17], [10.4, 12.6], [zi-4, zi]);
      slab([-11.2, 11.2], [L-5, L], [zi-4, zi]);                   // czytnik SD
    }
    for (q=snaps) translate([q[0]*(IW/2-0.2), q[1], zi-1.8]) rotate([90,0,0]) cylinder(d=1.0, h=8, center=true, $fn=16);
    slab([-W/2, -IW/2-0.1], [usb_y-4.75, usb_y+4.75], [usb_z+1.9, zi+e]);
    // kolki dociskajace sterownik i plyte
    for (i=[0,1,2]) translate([drh[i][0], drh[i][1], dz+drv_t+0.1]) cylinder(d1=4, d2=5, h=zi-dz-drv_t-0.1+e);
    for (s=[-1,1]) slab([s*19.2-1.4, s*19.2+1.4], [4.4, 9.6], [zi-0.3, zi+e]);
    // progi czytnika SD, akumulatora i barometru
    for (x=[-11.4, 10.6]) slab([x, x+0.8], [top0+1, top0+15], [zi-2.5, zi+e]);
    slab([akx+aku[0]+0.4, akx+aku[0]+1.4], [44, 98], [zi-3, zi+e]);
    for (y=[bmp_c[1]-8.7, bmp_c[1]+7.7]) slab([bmp_c[0]-5, bmp_c[0]+5], [y, y+1], [zi-2, zi+e]);
    intersection() { for (p = lidpts) translate([p[0], p[1], zi-1.5]) cylinder(d=6.8, h=1.5+e);
      linear_extrude(H) inner(0.15); }
  }
  for (p = lidpts) translate([p[0], p[1], zi-3]) { cylinder(d=2.9, h=9); translate([0,0,3.7]) cylinder(d=5.2, h=5); }
  for (a=[45:90:315]) translate([cl_c[0]+8*cos(a), cl_c[1]+8*sin(a), zi-e]) { cylinder(d=2.8, h=5); cylinder(d1=5.2, d2=2.8, h=1.3); }
  translate([bmp_c[0], bmp_c[1], zi-1]) cylinder(d=1.2, h=6);      // otworek barometru
  usb_plug_pocket();
}

// ---------- 3. ZACZEP ----------
module zaczep() difference() {
  garmin_cleat();
  for (a=[45:90:315]) translate([8*cos(a), 8*sin(a), -e]) cylinder(d=2.1, h=3.1);
  translate([-20,-20-15.2,-1]) cube([40,20,3]);                    // plaska krawedz do druku na stojaco
}

// ---------- 4. PLYTA NOSNA (oslania szklo, trzyma sterownik) ----------
module nosnik() difference() {
  union() {
    slab([-28.2, 28.2], [dry[0], dy+dl-0.6], [cz, cz+ct]);
    for (s=[-1,1]) slab(s>0 ? [11.3, 17.7] : [-17.7, -11.3], [95, top0+7], [cz, cz+ct]);
    for (p = drh) translate([p[0], p[1], cz+ct-e]) { cylinder(d=4.4, h=dz-cz-ct+e); cylinder(d=2.3, h=dz-cz-ct+drv_t); }
    for (x=[[-26,-1.5],[7.5,akx+aku[0]]]) slab(x, [40.0, 40.9], [cz+ct-e, cz+ct+3]);
    slab([akx+aku[0]+0.4, akx+aku[0]+1.4], [44, 98], [cz+ct-e, cz+ct+3]);
  }
  slab([16.4, 30], [0, 39.5], [0, 20]);                            // miejsce na tasme ekranu
  for (p = carpts) translate([p[0], p[1], 0]) cylinder(d=2.9, h=20);
}

// ---------- 5. DOCISK PRZYCISKOW ----------
module docisk() difference() {
  union() {
    slab([-17.3, 17.3], [3.1, 8.3], [5.6, zi-0.4]);
    for (s=[-1,1]) slab(s>0 ? [17.2, 20.9] : [-20.9, -17.2], [3.6, 10.5], [4.0, zi-0.4]);
  }
  for (x = bx) translate([x, 0, bz]) rotate([90,0,0]) linear_extrude(40, center=true) square([7, 7.6], center=true);
  for (x=[-6.35, 6.35]) translate([x, 4.2, bz]) rotate([-90,0,0]) cylinder(d=1.7, h=10);
}

// ---------- 6. MEMBRANA PRZYCISKOW (TPU) ----------
module przyciski() naY(wall) {
  translate([0,0,-1.0]) linear_extrude(1.0) offset(1.5) square([35.4, 6.6], center=true);
  for (x = bx) translate([x,0,-e]) {
    linear_extrude(wall+0.6) capshape();
    hull() { translate([0,0,wall+0.6-e]) linear_extrude(e) capshape(); translate([0,0,wall+1.3]) linear_extrude(e) capshape(-0.7); }
  }
}
// ---------- 7. ZASLEPKA USB (TPU) ----------
module zaslepka() {
  linear_extrude(1.1) offset(2.85) square([6.8, 1.2], center=true);
  linear_extrude(5.5) offset(1.1) square([6.1, 0.2], center=true);
  translate([6.0,-1,0]) cube([4,2,0.8]);
}

// ---------- makiety czesci ----------
module m_ekran() slab([-dw/2, dw/2], [dy, dy+dl], [ft+0.05, ft+0.05+dth]);
module m_tasma() { slab([-10.6, 10.6], [dy-1.3, dy], [ft+0.3, ft+1.7]);       // zawiniecie
  slab([-6.3, 6.3], [dy-1.2, dy+20], [ft+1.2, ft+1.6]);
  slab([-6.3, 28.2], [dy+14.5, dy+23.5], [ft+1.2, ft+1.6]);
  slab([16.6, 28.2], [usb_y-6.8, usb_y+6.8], [ft+1.2, 9]); }                  // zagiecie 45 st. i dojscie do zlacza
module m_drv() { difference() { slab(drx, dry, [dz, dz+drv_t]);
     for (p = drh) translate([p[0], p[1], 0]) cylinder(d=2.7, h=30); }
  slab([drx[1]-6.2, drx[1]-0.4], [usb_y-8.2, usb_y+8.2], [dz+drv_t-e, dz+drv_t+2.5]);
  slab([-1.0, 7.6], [dry[0]+3.2, dry[0]+10.5], [dz+drv_t-e, dz+drv_t+6.3]);   // gniazdo baterii
  slab([-0.8, 7.2], [dry[0]+0.3, dry[0]+3.3], [dz+drv_t+0.5, dz+drv_t+6]);    // wtyk z przewodami
  slab([-0.6, 7.6], [dry[1]-3.6, dry[1]], [dz+drv_t-e, dz+drv_t+2]);          // wylacznik
  slab([1.5, 5.5], [dry[1]-e, dry[1]+1.2], [dz+drv_t+0.5, dz+drv_t+1.5]);
  for (y=[-7.62, 7.62]) slab([-25.3, -7.0], [usb_y+y-1.3, usb_y+y+1.3], [dz+drv_t-e, xz]); }
module m_xiao() { slab([-26.9, -5.9], [usb_y-8.9, usb_y+8.9], [xz+0.02, xz+1.0]);
  slab([-28.5, -21], [usb_y-4.5, usb_y+4.5], [xz+1.0-e, xz+4.2]);
  slab([-20.5, -8], [usb_y-6.5, usb_y+6.5], [xz+1.0-e, xz+3.2]); }
module m_gps() slab([-gps[0]/2, gps[0]/2], [top0+0.3, top0+0.3+gps[1]], [ft+0.2, ft+0.2+gps[2]]);
module m_aku() slab([akx, akx+aku[0]], [aky, aky+aku[1]], [akz, akz+aku[2]]);
module m_sd() slab([-10.25, 10.25], [top0+0.4, top0+18.4], [zi-3.4, zi-0.2]);
module m_bmp() slab([bmp_c[0]-5.8, bmp_c[0]+5.8], [bmp_c[1]-7.6, bmp_c[1]+7.6], [zi-3.2, zi-0.1]);
module m_btn() { slab([-16.7, 16.7], [8.3, 9.9], [bz-4.8, bz+4.8]);
  slab([-16, 16], [9.9-e, 11.4], [bz-3, bz+3]);
  for (x=bx) { slab([x-3, x+3], [4.8, 8.3+e], [bz-3, bz+3]); translate([x,3.3,bz]) rotate([-90,0,0]) cylinder(d=3.4, h=2); } }
module m_szybka() translate([0, ay+al/2-pane_l/2, 0]) linear_extrude(1.0) rr(pane_w, pane_l, 2);
module m_obraz() translate([0,0,ft-0.3]) slab([-aw/2, aw/2], [ay, ay+al], [0, 0.3]);
module zaczep_z() translate([cl_c[0], cl_c[1], H]) zaczep();

echo(W=W, L=L, H=H, zi=zi);
if (part=="przod") przod(); else if (part=="tyl") tyl(); else if (part=="zaczep") zaczep();
else if (part=="nosnik") nosnik(); else if (part=="docisk") docisk(); else if (part=="przyciski") przyciski();
else if (part=="zaslepka") zaslepka(); else if (part=="zaczep_z") zaczep_z();
else if (part=="m_ekran") m_ekran(); else if (part=="m_tasma") m_tasma(); else if (part=="m_drv") m_drv();
else if (part=="m_xiao") m_xiao(); else if (part=="m_gps") m_gps(); else if (part=="m_aku") m_aku();
else if (part=="m_sd") m_sd(); else if (part=="m_bmp") m_bmp(); else if (part=="m_btn") m_btn(); else if (part=="m_szybka") m_szybka();
else if (part=="druk_tyl") rotate([180,0,0]) tyl(); else if (part=="druk_zaczep") rotate([90,0,0]) zaczep();
else if (part=="druk_docisk") rotate([180,0,0]) docisk(); else if (part=="druk_przyciski") rotate([-90,0,0]) przyciski();
else if (part=="v_przod") { color("#26282a") { przod(); przyciski(); } color("#d9d9d2") m_obraz(); color("#f4f4f0") m_ekran(); }
else if (part=="v_tyl") { color("#26282a") { przod(); zaczep_z(); przyciski(); } color("#ff8c1a") tyl();
  color("#d9d9d2") m_obraz(); color("#f4f4f0") m_ekran(); }
else if (part=="v_wnetrze") { color("#26282a") { przod(); przyciski(); docisk(); } color("#5b6066") nosnik(); color("#f4f4f0") m_ekran();
  color("#d98c1a") m_tasma(); color("#1f7a3a") m_drv(); color("#2255aa") m_xiao(); color("#c9b48a") m_gps(); color("#b9bec4") m_aku(); color("#1f7a3a") m_btn();
  color("#8a2be2") m_bmp(); }
else if (part=="v_czesci") { color("#26282a") { przod(); translate([0,-14,0]) przyciski(); translate([0,0,24]) docisk(); translate([0,0,96]) zaczep_z(); }
  color("#f4f4f0") translate([0,0,22]) m_ekran(); color("#5b6066") translate([0,0,36]) nosnik();
  translate([0,0,50]) { color("#1f7a3a") m_drv(); color("#2255aa") translate([0,0,6]) m_xiao(); color("#b9bec4") m_aku(); color("#c9b48a") m_gps(); }
  translate([0,0,62]) { color("#b03030") m_sd(); color("#8a2be2") m_bmp(); } color("#ff8c1a") translate([0,0,78]) tyl(); }
else { color("#26282a") { przod(); translate([0,0,30]) zaczep_z(); } color("#ff8c1a") translate([0,0,30]) tyl(); }
