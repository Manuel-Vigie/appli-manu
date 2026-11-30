/* Ma pièce en plus : vue 3D réaliste (three.js, tout en local, sans réseau).
   Repère de l'appli : x le long de la façade, y de la maison vers l'avant, z vers le haut (mètres).
   Repère three.js : X = x, Y = z, Z = y. Les textures sont dessinées dans le code (aucune image). */
import {
  WebGLRenderer, Scene, PerspectiveCamera, Group, Mesh, BoxGeometry, PlaneGeometry, CylinderGeometry, SphereGeometry, IcosahedronGeometry,
  BufferGeometry, Float32BufferAttribute, ExtrudeGeometry, Shape, Path, Matrix4, Vector3, Color, Fog,
  MeshStandardMaterial, MeshPhysicalMaterial, MeshBasicMaterial, HemisphereLight, DirectionalLight, AmbientLight, PointLight,
  CanvasTexture, RepeatWrapping, SRGBColorSpace, ACESFilmicToneMapping, PCFShadowMap, Raycaster, Vector2, PMREMGenerator, BackSide, DoubleSide
} from "three";
import { OrbitControls } from "three/examples/jsm/controls/OrbitControls.js";
import { mergeGeometries } from "three/examples/jsm/utils/BufferGeometryUtils.js";

/* ---------- textures dessinées ---------- */
function hasard(g) { return function () { g = (g * 16807) % 2147483647; return (g - 1) / 2147483646; }; }
function toile(w, h, dessin) {
  var c = document.createElement("canvas"); c.width = w; c.height = h; dessin(c.getContext("2d"), w, h);
  return c;
}
var cacheTex = {};
function texture(nom, rep, couleur) {
  var cle = nom + (couleur ? "" : "-relief");
  if (!cacheTex[cle]) {
    var t = new CanvasTexture(DESSINS_TEX[nom](couleur));
    t.wrapS = t.wrapT = RepeatWrapping; t.anisotropy = 4;
    if (couleur) t.colorSpace = SRGBColorSpace;
    cacheTex[cle] = t;
  }
  var t2 = cacheTex[cle].clone(); t2.needsUpdate = true;
  t2.repeat.set(rep[0], rep[1]);
  return t2;
}
function grain(ctx, w, h, n, teintes, taille, graine) {
  var r = hasard(graine || 7);
  for (var i = 0; i < n; i++) { ctx.fillStyle = teintes[Math.floor(r() * teintes.length)]; var s = (0.4 + r()) * taille; ctx.fillRect(r() * w, r() * h, s, s); }
}
var DESSINS_TEX = {
  enduit: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#D6A15E" : "#808080"; x.fillRect(0, 0, w, h);
    grain(x, w, h, 9000, c ? ["#C98F4D", "#E0B272", "#CF9A58", "#DDAA66", "#B9844A"] : ["#6a6a6a", "#9a9a9a", "#7a7a7a", "#888"], 1.6, 3);
  }); },
  blanc: function (c) { return toile(128, 128, function (x, w, h) { x.fillStyle = c ? "#F1EEE7" : "#808080"; x.fillRect(0, 0, w, h); grain(x, w, h, 1500, c ? ["#E9E5DC", "#F7F5F0"] : ["#777", "#888"], 1.2, 5); }); },
  tuiles: function (c) { return toile(256, 256, function (x, w, h) {
    /* tuiles canal : 5 colonnes, 2 rangs par motif */
    var r = hasard(11), cols = 5, cw = w / cols;
    for (var rang = 0; rang < 2; rang++) for (var i = 0; i < cols; i++) {
      var y0 = rang * h / 2, base = c ? ["#B4583A", "#C0663F", "#A94E33", "#BC6A48", "#9F4A30"][Math.floor(r() * 5)] : "#808080";
      var g = x.createLinearGradient(i * cw, 0, (i + 1) * cw, 0);
      var dessus = (i % 2 === 0);
      g.addColorStop(0, c ? "rgba(60,25,15,1)" : "#303030"); g.addColorStop(dessus ? 0.18 : 0.25, base); g.addColorStop(0.5, c ? (dessus ? "#D98A63" : base) : (dessus ? "#e0e0e0" : "#606060"));
      g.addColorStop(dessus ? 0.82 : 0.75, base); g.addColorStop(1, c ? "rgba(60,25,15,1)" : "#303030");
      x.fillStyle = g; x.fillRect(i * cw, y0, cw, h / 2);
      var o = x.createLinearGradient(0, y0 + h / 2 - 14, 0, y0 + h / 2); o.addColorStop(0, "rgba(0,0,0,0)"); o.addColorStop(1, "rgba(30,10,5,.55)");
      x.fillStyle = o; x.fillRect(i * cw, y0, cw, h / 2);
      if (c) { x.globalAlpha = 0.18; grain(x, cw, h / 2, 120, ["#6b3a22", "#e7b08a"], 2, i + rang * 9); x.globalAlpha = 1; }
    }
  }); },
  herbe: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#6E8B3D" : "#808080"; x.fillRect(0, 0, w, h);
    grain(x, w, h, 14000, c ? ["#5E7B33", "#7D9A47", "#88A552", "#56722E", "#6A8840", "#94AE5E"] : ["#606060", "#a0a0a0"], 2.2, 4);
  }); },
  dalle: function (c) { return toile(256, 256, function (x, w, h) {
    var r = hasard(21);
    for (var i = 0; i < 4; i++) for (var j = 0; j < 4; j++) {
      x.fillStyle = c ? ["#D8CDB8", "#D2C6AF", "#DDD3C0", "#CFC2AA"][Math.floor(r() * 4)] : "#a0a0a0"; x.fillRect(i * 64, j * 64, 64, 64);
    }
    if (c) grain(x, w, h, 3000, ["#C9BDA5", "#E3DACA"], 1.4, 2);
    x.fillStyle = c ? "#A89C86" : "#404040"; for (i = 0; i <= 4; i++) { x.fillRect(i * 64 - 1, 0, 2, h); x.fillRect(0, i * 64 - 1, w, 2); }
  }); },
  parquet: function (c) { return toile(256, 256, function (x, w, h) {
    var r = hasard(33); x.fillStyle = c ? "#B98A5A" : "#a0a0a0"; x.fillRect(0, 0, w, h);
    for (var j = 0; j < 8; j++) {
      var dec = r() * 256;
      for (var k = -1; k < 2; k++) {
        x.fillStyle = c ? ["#B98A5A", "#C4976A", "#AD7E50", "#C79C70", "#B48452"][Math.floor(r() * 5)] : "#a0a0a0";
        x.fillRect(dec + k * 256 * 0.66, j * 32, 256 * 0.66, 32);
        if (c) { x.strokeStyle = "rgba(90,60,30,.25)"; for (var l = 0; l < 4; l++) { x.beginPath(); x.moveTo(dec + k * 169, j * 32 + 4 + l * 7 + r() * 3); x.bezierCurveTo(dec + k * 169 + 50, j * 32 + l * 7 + r() * 8, dec + k * 169 + 110, j * 32 + l * 7 + 8, dec + k * 169 + 169, j * 32 + 4 + l * 7); x.stroke(); } }
        x.fillStyle = c ? "rgba(70,45,20,.6)" : "#404040"; x.fillRect(dec + k * 256 * 0.66, j * 32, 1.5, 32);
      }
      x.fillStyle = c ? "rgba(70,45,20,.55)" : "#404040"; x.fillRect(0, j * 32, w, 1.5);
    }
  }); },
  bois: function (c) { return toile(128, 512, function (x, w, h) {
    x.fillStyle = c ? "#D9B47A" : "#909090"; x.fillRect(0, 0, w, h);
    var r = hasard(5);
    for (var i = 0; i < 26; i++) {
      x.strokeStyle = c ? "rgba(150,100,45," + (0.15 + r() * 0.3) + ")" : "rgba(40,40,40,.5)"; x.lineWidth = 0.6 + r() * 1.6; x.beginPath();
      var px = r() * w; x.moveTo(px, 0); for (var y = 0; y <= h; y += 32) x.lineTo(px + Math.sin(y / 60 + i) * 3, y); x.stroke();
    }
  }); },
  osb: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#C9A066" : "#909090"; x.fillRect(0, 0, w, h);
    var r = hasard(9);
    for (var i = 0; i < 900; i++) {
      x.save(); x.translate(r() * w, r() * h); x.rotate(r() * Math.PI);
      x.fillStyle = c ? ["#D8B57E", "#B98F55", "#E3C493", "#A9804A", "#CDA46C"][Math.floor(r() * 5)] : ["#808080", "#a8a8a8", "#707070"][Math.floor(r() * 3)];
      x.fillRect(-12 - r() * 10, -2.5, 24 + r() * 20, 5 + r() * 3); x.restore();
    }
  }); },
  volet: function (c) { return toile(64, 256, function (x, w, h) {
    x.fillStyle = c ? "#22406B" : "#808080"; x.fillRect(0, 0, w, h);
    for (var y = 0; y < h; y += 12) { x.fillStyle = c ? "#16304F" : "#404040"; x.fillRect(0, y, w, 3); x.fillStyle = c ? "#3A5C8A" : "#b0b0b0"; x.fillRect(0, y + 3, w, 2); }
  }); },
  ciel: function () { return toile(4, 256, function (x, w, h) {
    var g = x.createLinearGradient(0, 0, 0, h);
    g.addColorStop(0, "#5D93D0"); g.addColorStop(0.45, "#A9C9EA"); g.addColorStop(0.5, "#E8EEF0"); g.addColorStop(0.52, "#A7A68E"); g.addColorStop(1, "#6F6E58");
    x.fillStyle = g; x.fillRect(0, 0, w, h);
  }); },
  fond: function () { return toile(4, 256, function (x, w, h) {
    var g = x.createLinearGradient(0, 0, 0, h); g.addColorStop(0, "#6FA0D8"); g.addColorStop(0.7, "#CFE0EF"); g.addColorStop(1, "#EEF2EE"); x.fillStyle = g; x.fillRect(0, 0, w, h);
  }); }
};

/* ---------- matières ---------- */
function matieres(acier) {
  function relief(nom, rep, couleur, plus) {
    return new MeshStandardMaterial(Object.assign({ map: texture(nom, rep, true), bumpMap: texture(nom, rep, false), bumpScale: 1.2, roughness: 0.92, color: couleur || 0xffffff }, plus || {}));
  }
  return {
    enduit: relief("enduit", [1, 1]), dedans: relief("blanc", [1, 1], 0xffffff, { roughness: 0.95, bumpScale: 0.3 }),
    tuiles: relief("tuiles", [1, 1], 0xffffff, { roughness: 0.8, bumpScale: 3 }),
    bac: new MeshStandardMaterial({ color: 0xA9502F, roughness: 0.5, metalness: 0.25 }),
    dessousBac: new MeshStandardMaterial({ color: 0xF2F2EE, roughness: 0.7, metalness: 0.1 }),
    alu: new MeshStandardMaterial({ color: 0x3B3F44, roughness: 0.42, metalness: 0.55 }),
    zinc: new MeshStandardMaterial({ color: 0x45494E, roughness: 0.38, metalness: 0.6 }),
    vitre: new MeshPhysicalMaterial({ color: 0xB9D6E3, roughness: 0.04, metalness: 0.0, transparent: true, opacity: 0.32, envMapIntensity: 1.6, side: DoubleSide, depthWrite: false }),
    volet: relief("volet", [1, 1], 0xffffff, { roughness: 0.6, bumpScale: 1.5 }),
    herbe: relief("herbe", [14, 14], 0xffffff, { roughness: 1, bumpScale: 2 }),
    dalle: relief("dalle", [3, 3], 0xffffff, { roughness: 0.85, bumpScale: 0.6 }),
    parquet: relief("parquet", [0.8, 0.8], 0xffffff, { roughness: 0.55, bumpScale: 0.4 }),
    bois: relief("bois", [1, 1], 0xffffff, { roughness: 0.85, bumpScale: 0.8 }),
    boisTraite: relief("bois", [1, 1], 0xA7B47A, { roughness: 0.85, bumpScale: 0.8 }),
    lamelle: relief("bois", [1, 1], 0xD9A36A, { roughness: 0.8, bumpScale: 0.8 }),
    osb: relief("osb", [1, 1], 0xffffff, { roughness: 0.9, bumpScale: 1.4 }),
    acier: new MeshStandardMaterial({ color: 0xB8C2CB, roughness: 0.35, metalness: 0.75 }),
    acierBas: new MeshStandardMaterial({ color: 0x8FA79A, roughness: 0.4, metalness: 0.6 }),
    tronc: new MeshStandardMaterial({ color: 0x6B5844, roughness: 1 }),
    feuilles: new MeshStandardMaterial({ color: 0x7A8A58, roughness: 0.95 }),
    haie: new MeshStandardMaterial({ color: 0x4E6B35, roughness: 1, flatShading: true }),
    pierre: new MeshStandardMaterial({ color: 0xE6DDCB, roughness: 0.9 }),
    existant: relief("enduit", [1, 1], 0xC9C3B6, { roughness: 0.95 }),
    porte: relief("bois", [1, 1], 0x8A6A4A, { roughness: 0.7, bumpScale: 0.6 }),
    toitExistant: new MeshStandardMaterial({ color: 0x6D7685, roughness: 0.6, metalness: 0.3 })
  };
}
/* UV « boîte » en mètres : chaque face reçoit les coordonnées de ses deux grands axes */
function uvMetres(geo, echelle, sens) {
  var p = geo.attributes.position, n = geo.attributes.normal, uv = [];
  for (var i = 0; i < p.count; i++) {
    var ax = Math.abs(n.getX(i)), ay = Math.abs(n.getY(i)), az = Math.abs(n.getZ(i)), u, v;
    if (ax >= ay && ax >= az) { u = p.getZ(i); v = p.getY(i); } else if (ay >= az) { u = p.getX(i); v = p.getZ(i); } else { u = p.getX(i); v = p.getY(i); }
    if (sens) { var t = u; u = v; v = t; }
    uv.push(u / echelle, v / echelle);
  }
  geo.setAttribute("uv", new Float32BufferAttribute(uv, 2));
  return geo;
}
function boite(lx, ly, lz, mat, x, y, z, ombre) {
  var g = uvMetres(new BoxGeometry(lx, ly, lz), 1), m = new Mesh(g, mat);
  m.position.set(x, y, z); m.castShadow = ombre !== false; m.receiveShadow = true; return m;
}

/* ---------- construction de la scène ---------- */
function construire(d, mat) {
  var A = d.A, B = d.B, H = d.H, Hf = d.Hf, M = d.maison && d.maison.visible ? d.maison : null, EPT = 0.1, EPM = 0.2;
  var tout = new Group(), murs = new Group(), toit = new Group(), dedans = new Group(), structure = new Group(), maison = new Group(), decor = new Group();
  tout.add(murs, toit, dedans, structure, maison, decor);
  function hauteur(k, u) { return k === "f" ? Hf : H + (Hf - H) * u / B; }
  var pente = Math.max(0, (H - Hf) / B);

  /* sol : pelouse, terrasse */
  var hg = M ? -M.dec : 0, hd = M ? M.l - M.dec : A;
  var gazon = new Mesh(uvMetres(new PlaneGeometry(60, 60).rotateX(-Math.PI / 2), 1), mat.herbe);
  gazon.material.map.repeat.set(1 / 3, 1 / 3); gazon.material.bumpMap.repeat.set(1 / 3, 1 / 3);
  gazon.position.set(A / 2, -0.12, 6); gazon.receiveShadow = true; decor.add(gazon);
  var tg = Math.min(-0.6, hg - 0.2), td = Math.max(A + 0.6, hd + 0.2), tp = B + 1.4;
  var dal = boite(td - tg, 0.12, tp, mat.dalle, (tg + td) / 2, -0.06, tp / 2, false); decor.add(dal);
  [[tg - 0.03, td + 0.03, tp + 0.03]].forEach(function (b) { decor.add(boite(b[1] - b[0], 0.14, 0.06, mat.pierre, (b[0] + b[1]) / 2, -0.05, b[2], false)); });

  /* la maison : volume, fenêtres, volets, toit à deux pentes */
  if (M) {
    var prof = 8, mh = M.h, x0 = hg, x1 = hd, L = x1 - x0;
    var corps = new Mesh(uvMetres(new BoxGeometry(L, mh, prof), 1), mat.enduit); corps.position.set((x0 + x1) / 2, mh / 2, -prof / 2); corps.castShadow = corps.receiveShadow = true; maison.add(corps);
    maison.add(boite(L + 0.04, 0.35, prof + 0.04, mat.pierre, (x0 + x1) / 2, 0.06, -prof / 2, false));
    var debord = 0.45, montee = 0.32 * (prof / 2 + debord), ang = Math.atan2(montee, prof / 2 + debord), lp = Math.hypot(montee, prof / 2 + debord);
    [-1, 1].forEach(function (s) {
      var pan = new Mesh(new BoxGeometry(L + 0.6, 0.1, lp), mat.tuiles);
      uvMetres(pan.geometry, 1.1, false);
      pan.position.set((x0 + x1) / 2, mh + montee / 2 + 0.05, -prof / 2 + s * (prof / 2 + debord) / 2);
      pan.rotation.x = s * ang; pan.castShadow = pan.receiveShadow = true; maison.add(pan);
    });
    var faitage = new Mesh(new CylinderGeometry(0.09, 0.09, L + 0.6, 12), mat.tuiles); faitage.rotation.z = Math.PI / 2; faitage.position.set((x0 + x1) / 2, mh + montee + 0.1, -prof / 2); maison.add(faitage);
    [x0, x1].forEach(function (x) {
      var s = new Shape(); s.moveTo(-prof / 2, 0); s.lineTo(prof / 2, 0); s.lineTo(0, montee); s.closePath();
      var pg = new Mesh(uvMetres(new ExtrudeGeometry(s, { depth: 0.02, bevelEnabled: false }), 1), mat.enduit);
      pg.rotation.y = Math.PI / 2; pg.position.set(x - 0.01, mh, -prof / 2); pg.castShadow = true; maison.add(pg);
    });
    maison.add(boite(L + 0.6, 0.12, 0.25, mat.enduit, (x0 + x1) / 2, mh - 0.02, 0.12));
    M.ouv.forEach(function (o) {
      var u0 = x0 + o.pos, l = o.l, h = o.h, z0 = o.allege, xc = u0 + l / 2, cadre = 0.06;
      var g = new Group(); g.position.set(xc, z0, 0);
      var vit = new Mesh(new PlaneGeometry(l - 2 * cadre, h - 2 * cadre), o.type === "porte" ? mat.porte : mat.vitre); vit.position.set(0, h / 2, 0.02); g.add(vit);
      var fond = new Mesh(new PlaneGeometry(l, h), new MeshStandardMaterial({ color: 0x2b3138, roughness: 0.9 })); fond.position.set(0, h / 2, 0.003); g.add(fond);
      [[l, cadre, 0, cadre / 2], [l, cadre, 0, h - cadre / 2], [cadre, h, -l / 2 + cadre / 2, h / 2], [cadre, h, l / 2 - cadre / 2, h / 2]].forEach(function (b) { g.add(boite(b[0], b[1], 0.06, mat.alu, b[2], b[3], 0.03)); });
      if (o.type !== "porte") g.add(boite(cadre * 0.7, h, 0.05, mat.alu, 0, h / 2, 0.03));
      g.add(boite(l + 0.12, 0.05, 0.14, mat.pierre, 0, -0.025, 0.07));
      if (z0 >= 1.2) [-1, 1].forEach(function (s) {
        var v = new Mesh(uvMetres(new BoxGeometry(l / 2, h, 0.03), 1, true), mat.volet); v.position.set(s * (l / 2 + l / 4 + 0.04), h / 2, 0.03); v.castShadow = true; g.add(v);
      });
      maison.add(g);
    });
  }

  if (!M) { var fondMur = boite(A + 1.2, H + 0.9, 0.3, mat.enduit, A / 2, (H + 0.9) / 2, -0.15); maison.add(fondMur); }

  /* murs de la pièce : enduit dehors, plâtre dedans, trous des ouvertures */
  var cotes = {
    g: { o: new Vector3(0, 0, 0), u: new Vector3(0, 0, -1), w: new Vector3(1, 0, 0), L: B, u0: function (p, l) { return -(p + l); } },
    d: { o: new Vector3(A, 0, 0), u: new Vector3(0, 0, 1), w: new Vector3(-1, 0, 0), L: B, u0: function (p) { return p; } },
    f: { o: new Vector3(0, 0, B), u: new Vector3(-1, 0, 0), w: new Vector3(0, 0, -1), L: A, u0: function (p, l) { return -(p + l); } }
  };
  var dessus = new Vector3(0, 1, 0);
  function repere(k) { var c = cotes[k]; return new Matrix4().makeBasis(c.u, dessus, c.w).setPosition(c.o); }
  var finition = d.murs === "alu" ? null : d.fini === "bardage" ? "bardage" : "enduit";
  ["g", "d", "f"].forEach(function (k) {
    if (!d.fermer[k]) {
      /* mur déjà là : un mur simple, sans ouverture */
      var c0 = cotes[k], L0 = k === "f" ? A : (d.fermer.f ? B - EPM : B), sg = k === "g" || k === "f" ? -1 : 1, sh = new Shape(), a0 = sg < 0 ? -L0 : 0, b0 = sg < 0 ? 0 : L0;
      sh.moveTo(a0, 0); sh.lineTo(b0, 0); sh.lineTo(b0, hauteur(k, Math.abs(b0)) ); sh.lineTo(a0, hauteur(k, Math.abs(a0))); sh.closePath();
      var mx = new Mesh(uvMetres(new ExtrudeGeometry(sh, { depth: EPM, bevelEnabled: false }).applyMatrix4(repere(k)), 1), mat.existant); mx.castShadow = mx.receiveShadow = true; murs.add(mx);
      return;
    }
    var c = cotes[k], L = k === "f" ? A : (d.fermer.f ? B - EPM : B), os = d.ouvertures.filter(function (o) { return o.mur === k; });
    var sens = k === "g" || k === "f" ? -1 : 1;
    function contour() {
      var s = new Shape(), a = sens < 0 ? -L : 0, b = sens < 0 ? 0 : L;
      function z(u) { return hauteur(k, sens < 0 ? -u : u) - 0.002; }
      s.moveTo(a, 0); s.lineTo(b, 0); s.lineTo(b, z(b)); s.lineTo(a, z(a)); s.closePath();
      os.forEach(function (o) { var u = c.u0(o.pos, o.l), t = new Path(); t.moveTo(u, o.allege); t.lineTo(u + o.l, o.allege); t.lineTo(u + o.l, o.allege + o.h); t.lineTo(u, o.allege + o.h); t.closePath(); s.holes.push(t); });
      return s;
    }
    var R = repere(k);
    if (d.murs === "alu") {
      var vitres = new Mesh(new ExtrudeGeometry(contour(), { depth: 0.02, bevelEnabled: false }), mat.vitre); vitres.geometry.applyMatrix4(new Matrix4().makeTranslation(0, 0, 0.06)); vitres.geometry.applyMatrix4(R); murs.add(vitres);
      var n = Math.ceil(L / 1.2);
      for (var i = 0; i <= n; i++) { var u = (sens < 0 ? -1 : 1) * L * i / n, hz = hauteur(k, L * i / n); var p = boite(0.07, hz, 0.1, mat.alu, 0, hz / 2, 0.06); p.applyMatrix4(R); p.position.add(new Vector3().copy(c.u).multiplyScalar(u)); murs.add(p); }
    } else {
      var ext = new Mesh(uvMetres(new ExtrudeGeometry(contour(), { depth: 0.03, bevelEnabled: false }).applyMatrix4(R), 1), finition === "bardage" ? mat.bois : mat.enduit);
      var inte = new Mesh(uvMetres(new ExtrudeGeometry(contour(), { depth: EPM - 0.03, bevelEnabled: false }).applyMatrix4(new Matrix4().makeTranslation(0, 0, 0.03)).applyMatrix4(R), 1), mat.dedans);
      ext.castShadow = inte.castShadow = ext.receiveShadow = inte.receiveShadow = true; murs.add(ext, inte);
    }
    os.forEach(function (o) {
      var g = new Group(), u = c.u0(o.pos, o.l), l = o.l, h = o.h, cad = 0.065, ep = 0.07, wz = 0.07;
      function piece(lx, ly, x, y, mt) { g.add(boite(lx, ly, ep, mt || mat.alu, u + x, o.allege + y, wz + ep / 2)); }
      piece(l, cad, l / 2, cad / 2); piece(l, cad, l / 2, h - cad / 2); piece(cad, h, cad / 2, h / 2); piece(cad, h, l - cad / 2, h / 2);
      var n = o.type === "baie" ? (l >= 3 ? 3 : 2) : o.type === "fenetre" ? (l > 1 ? 2 : 1) : 1;
      for (var i = 1; i < n; i++) piece(cad * 1.3, h, l * i / n, h / 2);
      if (o.type === "porte") { var pl = new Mesh(new BoxGeometry(l - 2 * cad, h - cad, 0.045), mat.alu); pl.position.set(u + l / 2, o.allege + h / 2, wz + ep / 2); g.add(pl); }
      else { var v = new Mesh(new PlaneGeometry(l - 2 * cad, h - 2 * cad), mat.vitre); v.position.set(u + l / 2, o.allege + h / 2, wz + ep / 2); v.castShadow = false; g.add(v); }
      if (o.type === "porte" || o.type === "portev") { var poi = boite(0.03, 0.2, 0.05, mat.zinc, u + (sens < 0 ? l * 0.12 : l * 0.88), o.allege + 1.0, wz + ep + 0.02); g.add(poi); }
      g.add(boite(l + 0.04, 0.035, 0.24, mat.alu, u + l / 2, o.allege - 0.0175 + (o.type === "fenetre" ? 0 : 0.01), 0.04));
      g.children.forEach(function (m) { m.castShadow = m.material !== mat.vitre; });
      g.applyMatrix4(R); murs.add(g);
    });
  });

  /* sol intérieur */
  if (d.sol) {
    var sl = boite(A - 2 * EPM + 0.02, 0.11, B - (d.fermer.f ? EPM : 0), mat.parquet, A / 2, 0.055, (B - (d.fermer.f ? EPM : 0)) / 2, false);
    dedans.add(sl);
  }

  /* toit déjà là : une simple dalle grise en pente */
  if (d.toit) {
    var lcE = Math.hypot(B + 0.2, (B + 0.2) * pente), te = new Mesh(new BoxGeometry(A + 0.2, EPT, lcE), mat.toitExistant);
    te.rotation.x = Math.atan(pente); te.position.set(A / 2, H + EPT / 2 - (lcE / 2) * Math.sin(Math.atan(pente)), (lcE / 2) * Math.cos(Math.atan(pente)));
    te.castShadow = te.receiveShadow = true; toit.add(te);
  }
  /* toit de la pièce : panneau imitation tuile, sous-face blanche, gouttière, solin */
  if (!d.toit) {
    var y1 = B + 0.2, x0r = -0.1, x1r = A + 0.1, za = H + EPT, ang2 = Math.atan(pente), lc = Math.hypot(y1, y1 * pente);
    var pasX = 0.25, pasS = 0.35, mont = 0.032, marche = 0.02, nx = Math.ceil((x1r - x0r) / 0.025), ss = [0];
    for (var s = pasS; s < lc - 0.001; s += pasS) ss.push(s - 0.0015, s);
    ss.push(lc);
    var pos = [], idx = [], cosA = Math.cos(ang2), sinA = Math.sin(ang2);
    for (var i = 0; i <= nx; i++) {
      var x = x0r + (x1r - x0r) * i / nx, onde = mont * (0.5 - 0.5 * Math.cos(2 * Math.PI * (x - x0r) / pasX));
      ss.forEach(function (s, j) {
        var fr = (s % pasS) / pasS; if (j > 0 && j % 2 === 1) fr = 1; var hs = marche * fr;
        var yy = s * cosA, zz = za - s * sinA, n = onde + hs;
        pos.push(x, zz + n * cosA, yy + n * sinA);
      });
    }
    var nj = ss.length;
    for (i = 0; i < nx; i++) for (var j = 0; j < nj - 1; j++) { var a = i * nj + j, b = a + nj; idx.push(a, a + 1, b, b, a + 1, b + 1); }
    var gt = new BufferGeometry(); gt.setAttribute("position", new Float32BufferAttribute(pos, 3)); gt.setIndex(idx); gt.computeVertexNormals();
    var couv = new Mesh(gt, mat.bac); couv.castShadow = couv.receiveShadow = true; toit.add(couv);
    var dessous = new Mesh(new PlaneGeometry(x1r - x0r, lc), mat.dessousBac);
    dessous.rotation.x = Math.PI / 2 + ang2; dessous.position.set((x0r + x1r) / 2, za - EPT - lc / 2 * sinA, lc / 2 * cosA); dessous.receiveShadow = true; dessous.castShadow = true; toit.add(dessous);
    /* rives et bord avant */
    [x0r - 0.01, x1r + 0.01].forEach(function (x) {
      var r = new Mesh(new BoxGeometry(0.03, EPT + 0.06, lc), mat.zinc); r.rotation.x = ang2; r.position.set(x, za - EPT / 2 - lc / 2 * sinA + 0.02, lc / 2 * cosA); r.castShadow = true; toit.add(r);
    });
    var zb = za - lc * sinA;
    toit.add(boite(x1r - x0r + 0.06, EPT + 0.04, 0.03, mat.zinc, (x0r + x1r) / 2, zb - EPT / 2 + 0.01, y1 + 0.01));
    var gout = new Mesh(new CylinderGeometry(0.075, 0.075, x1r - x0r + 0.1, 20, 1, true, Math.PI / 2, Math.PI), mat.zinc); gout.material.side = DoubleSide;
    gout.rotation.z = Math.PI / 2; gout.position.set((x0r + x1r) / 2, zb - EPT - 0.02, y1 + 0.09); gout.castShadow = true; toit.add(gout);
    var desc = new Mesh(new CylinderGeometry(0.04, 0.04, zb - EPT - 0.1, 14), mat.zinc); desc.position.set(x1r + 0.0, (zb - EPT - 0.1) / 2, y1 + 0.09); desc.castShadow = true; toit.add(desc);
    toit.add(boite(x1r - x0r + 0.06, 0.18, 0.04, mat.zinc, (x0r + x1r) / 2, za + 0.1, 0.03));
    /* poutre et appui visibles dedans */
    if (d.fermer.f) { var pt = boite(A - 2 * EPM, 0.22, 0.12, d.acier ? mat.acier : mat.lamelle, A / 2, Hf - 0.11, B - EPM - 0.06); uvMetres(pt.geometry, 1, true); dedans.add(pt); }
  }

  /* décor : olivier, haie */
  function arbre(x, z, t) {
    var g = new Group(), tr = new Mesh(new CylinderGeometry(0.09 * t, 0.16 * t, 1.6 * t, 8), mat.tronc); tr.position.y = 0.8 * t; tr.rotation.z = 0.08; tr.castShadow = true; g.add(tr);
    var r = hasard(Math.round(x * 100 + z * 7) + 99);
    for (var i = 0; i < 16; i++) { var f = new Mesh(new IcosahedronGeometry((0.32 + r() * 0.28) * t, 2), mat.feuilles); f.position.set((r() - 0.5) * 1.7 * t, (1.65 + r() * 1.0) * t, (r() - 0.5) * 1.5 * t); f.castShadow = true; g.add(f); }
    g.position.set(x, -0.12, z); decor.add(g);
  }
  arbre(td + 3.6, B + 0.6, 1.2); arbre(tg - 3.2, B + 3.5, 1.05); arbre(tg - 4.5, -3, 1.3);
  var r2 = hasard(42);
  for (var hx = tg - 6; hx < td + 6; hx += 0.7) { var bu = new Mesh(new IcosahedronGeometry(0.55 + r2() * 0.15, 1), mat.haie); bu.position.set(hx, 0.35, -prof3() - 4); bu.scale.y = 1.4; bu.castShadow = true; decor.add(bu); }
  function prof3() { return M ? 8 : 2; }

  /* structure : pièces de l'ossature, bois ou acier ; une pièce = un objet, pour la toucher */
  if (d.structure && d.structure.length) {
    var parCouleur = {};
    function matPiece(q) {
      if (q.neuve) return parCouleur.neuve = parCouleur.neuve || new MeshStandardMaterial({ map: mat.bois.map, color: 0xF3BE38, emissive: 0x4a3300, roughness: 0.6, metalness: d.acier && q.t !== "solive" ? 0.4 : 0 });
      if (q.t === "cadre") return mat.alu; if (q.t === "verre") return mat.vitre; if (q.t === "osb") return mat.osb; if (q.t === "gouttiere") return mat.zinc;
      if (q.t === "couverture") return parCouleur.couv = parCouleur.couv || new MeshStandardMaterial({ color: 0xA9502F, roughness: 0.5, metalness: 0.2, transparent: true, opacity: d.voirOsb ? 0.85 : 0.35, depthWrite: !!d.voirOsb });
      var cle = (q.couleur || "#D9B47A") + (d.acier && q.t !== "solive" ? "a" : "b");
      if (!parCouleur[cle]) {
        var teinte = new Color(q.couleur || "#D9B47A");
        parCouleur[cle] = d.acier && q.t !== "solive" ? new MeshStandardMaterial({ color: teinte.lerp(new Color(0xffffff), 0.15), roughness: 0.38, metalness: 0.7 })
          : new MeshStandardMaterial({ map: mat.bois.map, bumpMap: mat.bois.bumpMap, bumpScale: 0.8, color: teinte.lerp(new Color(0xffffff), 0.35), roughness: 0.85 });
      }
      return parCouleur[cle];
    }
    d.structure.forEach(function (q) {
      if ((q.t === "osb" || q.t === "couverture") && !d.voirOsb) return;
      var v = q.v.map(function (p) { return [p[0], p[2], p[1]]; }), F = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], pts = [];
      F.forEach(function (f) { [[0, 1, 2], [0, 2, 3]].forEach(function (t) { t.forEach(function (k) { pts.push.apply(pts, v[f[k]]); }); }); });
      /* chaque triangle tourné vers l'extérieur de la pièce */
      var cx = 0, cy = 0, cz = 0; v.forEach(function (p) { cx += p[0] / 8; cy += p[1] / 8; cz += p[2] / 8; });
      for (var t = 0; t < pts.length; t += 9) {
        var ax = pts[t + 3] - pts[t], ay = pts[t + 4] - pts[t + 1], az = pts[t + 5] - pts[t + 2], bx = pts[t + 6] - pts[t], by = pts[t + 7] - pts[t + 1], bz = pts[t + 8] - pts[t + 2];
        var nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
        var mx = (pts[t] + pts[t + 3] + pts[t + 6]) / 3 - cx, my = (pts[t + 1] + pts[t + 4] + pts[t + 7]) / 3 - cy, mz = (pts[t + 2] + pts[t + 5] + pts[t + 8]) / 3 - cz;
        if (nx * mx + ny * my + nz * mz < 0) for (var k2 = 0; k2 < 3; k2++) { var tmp = pts[t + 3 + k2]; pts[t + 3 + k2] = pts[t + 6 + k2]; pts[t + 6 + k2] = tmp; }
      }
      var g = new BufferGeometry(); g.setAttribute("position", new Float32BufferAttribute(pts, 3)); g.computeVertexNormals();
      var dx = Math.abs(v[1][0] - v[0][0]), dy = Math.max(Math.abs(v[4][1] - v[0][1]), Math.abs(v[7][1] - v[3][1])), dz = Math.abs(v[3][2] - v[0][2]);
      uvMetres(g, q.t === "osb" ? 1.2 : 0.6, dy >= dx && dy >= dz ? false : true);
      var me = new Mesh(g, matPiece(q)); me.castShadow = q.t !== "verre" && q.t !== "couverture"; me.receiveShadow = true;
      if (q.t === "verre") me.renderOrder = 2;
      function ecart(i, j) { return Math.hypot(v[j][0] - v[i][0], v[j][1] - v[i][1], v[j][2] - v[i][2]); }
      var lg = Math.max(ecart(0, 1), ecart(0, 3), ecart(0, 4), ecart(3, 7));
      me.userData = { nom: q.nom || "", long: lg };
      structure.add(me);
    });
  }
  /* les ombres */
  tout.traverse(function (o) { if (o.isMesh && o.material === mat.vitre) { o.castShadow = false; o.renderOrder = 2; } });
  return { tout: tout, murs: murs, toit: toit, dedans: dedans, structure: structure, maison: maison, decor: decor, centre: new Vector3(A / 2, Math.max(H, Hf) * 0.45, B / 2), cadre: M ? { c: new Vector3((Math.min(0, hg) + Math.max(A, hd)) / 2, (M.h + 1.6) * 0.42, B * 0.35 - 1), r: Math.max(Math.max(A, hd) - Math.min(0, hg), M.h + 1.6, B + 3) * 0.62 } : { c: new Vector3(A / 2, Math.max(H, Hf) * 0.45, B / 2), r: Math.max(A, B, H) * 0.7 } };
}

/* ---------- mise en route ---------- */
function monter(el, d, options) {
  options = options || {};
  var largeur = el.clientWidth || 340, hauteurV = options.hauteur || Math.round(largeur * 0.86);
  var rendu = new WebGLRenderer({ antialias: true, preserveDrawingBuffer: !!options.capture });
  rendu.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2)); rendu.setSize(largeur, hauteurV);
  rendu.toneMapping = ACESFilmicToneMapping; rendu.toneMappingExposure = 1.05; rendu.outputColorSpace = SRGBColorSpace;
  rendu.shadowMap.enabled = true; rendu.shadowMap.type = PCFShadowMap;
  el.innerHTML = ""; el.appendChild(rendu.domElement); rendu.domElement.style.display = "block"; rendu.domElement.style.width = "100%"; rendu.domElement.style.height = "auto";
  var scene = new Scene();
  var fond = new CanvasTexture(DESSINS_TEX.fond()); fond.colorSpace = SRGBColorSpace; scene.background = fond;
  scene.fog = new Fog(0xDDE7EC, 28, 70);
  /* reflets : un ciel simple */
  var pm = new PMREMGenerator(rendu), cielS = new Scene(), tc = new CanvasTexture(DESSINS_TEX.ciel()); tc.colorSpace = SRGBColorSpace;
  cielS.add(new Mesh(new SphereGeometry(50, 32, 16), new MeshBasicMaterial({ map: tc, side: BackSide })));
  scene.environment = pm.fromScene(cielS, 0.02).texture; scene.environmentIntensity = 0.55;
  var mat = matieres(d.acier);
  var s = construire(d, mat); scene.add(s.tout);
  scene.add(new HemisphereLight(0xDCEBFA, 0xB9AE95, 1.15));
  var lampe = new PointLight(0xFFF4E2, 5, 0, 1.4); lampe.position.set(d.A / 2, Math.min(d.H, d.Hf) - 0.4, d.B / 2); scene.add(lampe);
  var soleil = new DirectionalLight(0xFFF1DC, 2.6), c = s.centre;
  soleil.position.set(c.x - 7, 11, c.z + 9); soleil.target.position.copy(c); scene.add(soleil, soleil.target);
  soleil.castShadow = true; soleil.shadow.mapSize.set(2048, 2048); var sc = soleil.shadow.camera; sc.left = -11; sc.right = 11; sc.top = 11; sc.bottom = -11; sc.near = 1; sc.far = 40;
  soleil.shadow.bias = -0.0004; soleil.shadow.normalBias = 0.02; soleil.shadow.radius = 4;
  scene.add(new AmbientLight(0xffffff, 0.15));
  var cam = new PerspectiveCamera(40, largeur / hauteurV, 0.05, 200);
  var ctrl = new OrbitControls(cam, rendu.domElement);
  ctrl.enableDamping = false; ctrl.enablePan = true; ctrl.screenSpacePanning = true;
  var mode = options.mode || "facade";
  function afficher() { rendu.render(scene, cam); }
  ctrl.addEventListener("change", afficher);
  function regarder(angle, haut, dist) {
    var t = angle * Math.PI / 180, f = haut * Math.PI / 180, cc = s.cadre.c, D2 = dist || s.cadre.r / Math.tan(cam.fov / 2 * Math.PI / 180) / Math.min(1, cam.aspect) * 1.18;
    c = cc; ctrl.target.copy(c);
    cam.position.set(c.x + Math.sin(t) * Math.cos(f) * D2, c.y + Math.sin(f) * D2, c.z + Math.cos(t) * Math.cos(f) * D2);
    cam.lookAt(c); ctrl.update(); afficher();
  }
  /* dedans : on se met dos au mur opposé, à hauteur d'yeux, pour voir tout le côté regardé */
  function placerOeil(lacet) {
    var t = lacet * Math.PI / 180, sx = Math.sin(t), sz = Math.cos(t), recul = Math.max(0, Math.abs(sx) * d.A / 2 + Math.abs(sz) * d.B / 2 - 0.45);
    cam.position.set(d.A / 2 - sx * recul, 1.6, d.B / 2 - sz * recul);
    ctrl.target.set(cam.position.x + sx * 0.02, 1.598, cam.position.z + sz * 0.02);
  }
  function changerMode(m) {
    mode = m;
    var st = m === "structure", de = m === "dedans";
    s.murs.visible = !st; s.toit.visible = !st; s.dedans.visible = !st; s.structure.visible = st;
    ctrl.minPolarAngle = 0.15; ctrl.maxPolarAngle = Math.PI / 2 - 0.04;
    if (de) {
      ctrl.minDistance = ctrl.maxDistance = 0.02; placerOeil(options.angle || 0);
      ctrl.enablePan = false; ctrl.rotateSpeed = -0.35; ctrl.minPolarAngle = 0.6; ctrl.maxPolarAngle = 2.3;
      cam.fov = 75; cam.updateProjectionMatrix(); ctrl.update(); afficher();
    } else {
      ctrl.minDistance = 3; ctrl.maxDistance = 40; ctrl.enablePan = true; ctrl.rotateSpeed = 1; cam.fov = 40; cam.updateProjectionMatrix();
      regarder(options.angle === undefined ? 32 : options.angle, options.haut === undefined ? 20 : options.haut);
    }
  }
  changerMode(mode);
  /* toucher une pièce de la structure : son nom et sa longueur */
  var etiq = document.createElement("div"); etiq.className = "etiq3d"; etiq.hidden = true; el.appendChild(etiq);
  var choisie = null, depart = null, rc = new Raycaster(), pt = new Vector2();
  rendu.domElement.addEventListener("pointerdown", function (e) { depart = [e.clientX, e.clientY]; });
  rendu.domElement.addEventListener("pointerup", function (e) {
    if (!depart || Math.hypot(e.clientX - depart[0], e.clientY - depart[1]) > 6 || !s.structure.visible) return;
    var b = rendu.domElement.getBoundingClientRect(); pt.set((e.clientX - b.left) / b.width * 2 - 1, -(e.clientY - b.top) / b.height * 2 + 1);
    rc.setFromCamera(pt, cam);
    var t = rc.intersectObjects(s.structure.children, false).filter(function (x) { return x.object.userData.nom; })[0];
    if (choisie) { choisie.material = choisie.userData.avant; choisie = null; }
    if (t) {
      choisie = t.object; choisie.userData.avant = choisie.material;
      choisie.material = choisie.material.clone(); choisie.material.emissive = new Color(0x8a6400); choisie.material.transparent = false; choisie.material.opacity = 1;
      etiq.textContent = choisie.userData.nom + (choisie.userData.long > 0.05 ? " · " + choisie.userData.long.toFixed(2).replace(".", ",") + " m" : "");
      etiq.hidden = false;
    } else etiq.hidden = true;
    afficher();
  });
  /* cotes posées sur la scène */
  var cotesEl = (options.cotes || []).map(function (c) {
    var e = document.createElement("span"); e.className = "cote3d"; e.textContent = c.t; el.appendChild(e);
    return { e: e, p: new Vector3(c.p[0], c.p[2], c.p[1]) };
  });
  var montrerCotes = true;
  function placerCotes() {
    var w = rendu.domElement.clientWidth, h = rendu.domElement.clientHeight;
    cotesEl.forEach(function (c) {
      var q = c.p.clone().project(cam), dedansV = mode === "dedans";
      c.e.hidden = !montrerCotes || dedansV || q.z > 1 || Math.abs(q.x) > 1.05 || Math.abs(q.y) > 1.05;
      c.e.style.left = ((q.x + 1) / 2 * w).toFixed(0) + "px"; c.e.style.top = ((1 - q.y) / 2 * h).toFixed(0) + "px";
    });
  }
  ctrl.addEventListener("change", placerCotes); placerCotes();
  function taille() {
    var l = el.clientWidth || largeur, h = options.hauteur || Math.round(l * 0.86);
    rendu.setSize(l, h); cam.aspect = l / h; cam.updateProjectionMatrix(); placerCotes(); afficher();
  }
  function regarderDedans(lacet) { placerOeil(lacet); ctrl.update(); afficher(); }
  return {
    mode: function (m) { changerMode(m); placerCotes(); }, regarder: function (a, h) { regarder(a, h); placerCotes(); }, regarderDedans: regarderDedans, afficher: afficher, taille: taille, canvas: rendu.domElement,
    detruire: function () {
      ctrl.dispose();
      scene.traverse(function (o) { if (o.geometry) o.geometry.dispose(); if (o.material) [].concat(o.material).forEach(function (m) { Object.keys(m).forEach(function (k) { if (m[k] && m[k].isTexture) m[k].dispose(); }); m.dispose(); }); });
      pm.dispose(); rendu.dispose(); if (rendu.forceContextLoss) rendu.forceContextLoss(); el.innerHTML = "";
    }
  };
}
window.Piece3D = { monter: monter };
