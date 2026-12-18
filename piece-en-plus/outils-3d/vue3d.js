/* Ma pièce en plus : vue 3D réaliste (three.js, tout en local, sans réseau).
   Repère de l'appli : x le long de la façade, y de la maison vers l'avant, z vers le haut (mètres).
   Repère three.js : X = x, Y = z, Z = y. Les textures sont dessinées dans le code (aucune image). */
import {
  WebGLRenderer, Scene, PerspectiveCamera, Group, Mesh, BoxGeometry, PlaneGeometry, CylinderGeometry, SphereGeometry, IcosahedronGeometry,
  BufferGeometry, Float32BufferAttribute, ExtrudeGeometry, Shape, Path, Matrix4, Vector3, Color, Fog,
  MeshStandardMaterial, MeshPhysicalMaterial, MeshBasicMaterial, HemisphereLight, DirectionalLight, AmbientLight, PointLight,
  CanvasTexture, RepeatWrapping, SRGBColorSpace, Sprite, SpriteMaterial, ACESFilmicToneMapping, PCFShadowMap, Raycaster, Vector2, PMREMGenerator, BackSide, DoubleSide,
  OrthographicCamera, ShadowMaterial, ShapeUtils, EdgesGeometry, LineSegments, LineBasicMaterial, PCFSoftShadowMap
} from "three";
import { RoomEnvironment } from "three/examples/jsm/environments/RoomEnvironment.js";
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
  voletBlanc: function (c) { return toile(64, 256, function (x, w, h) {
    x.fillStyle = c ? "#F1F1EC" : "#808080"; x.fillRect(0, 0, w, h);
    for (var y = 0; y < h; y += 12) { x.fillStyle = c ? "#C9C9C2" : "#404040"; x.fillRect(0, y, w, 3); x.fillStyle = c ? "#FFFFFF" : "#b0b0b0"; x.fillRect(0, y + 3, w, 2); }
  }); },
  grain: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#D9D6CF" : "#808080"; x.fillRect(0, 0, w, h);
    grain(x, w, h, 12000, c ? ["#C4C0B6", "#E8E5DE", "#B5B0A5", "#CFCBC2", "#F0EEE8", "#A8A398"] : ["#5a5a5a", "#a8a8a8", "#707070", "#999"], 1.8, 13);
    if (c) { x.globalAlpha = 0.25; var r = hasard(17); for (var i = 0; i < 40; i++) { x.strokeStyle = r() > 0.5 ? "#8F8A80" : "#ffffff"; x.lineWidth = 0.6 + r(); x.beginPath(); var px = r() * w, py = r() * h; x.moveTo(px, py); x.lineTo(px + (r() - 0.5) * 60, py + r() * 50); x.stroke(); } x.globalAlpha = 1; }
  }); },
  lames: function (c) { return toile(256, 256, function (x, w, h) {
    var r = hasard(23), lb = 256 * 0.145;
    for (var i = 0; i * lb < w; i++) {
      x.fillStyle = c ? ["#7A5236", "#845A3B", "#6F4A31", "#8A6142", "#76503A"][Math.floor(r() * 5)] : "#a0a0a0"; x.fillRect(i * lb, 0, lb, h);
      if (c) { x.strokeStyle = "rgba(50,30,15,.25)"; for (var l = 0; l < 4; l++) { x.beginPath(); var px = i * lb + 4 + r() * (lb - 8); x.moveTo(px, 0); for (var y = 0; y <= h; y += 32) x.lineTo(px + Math.sin(y / 40 + l) * 1.5, y); x.stroke(); } }
      x.fillStyle = c ? "#2E1E12" : "#303030"; x.fillRect(i * lb, 0, 2, h);
      var cut = r() * h; x.fillRect(i * lb, cut, lb, 1.5);
    }
  }); },
  /* V43 : panneaux sandwich de façade, posés à l'horizontale (un joint par mètre, fines nervures) */
  /* V44 : les mêmes panneaux, de la couleur de l'enduit de la maison */
  facadeMaison: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#D6A15E" : "#9a9a9a"; x.fillRect(0, 0, w, h);
    grain(x, w, h, 2500, c ? ["#D19B58", "#DAA764", "#CF9956"] : ["#949494", "#a0a0a0"], 1.2, 5);
    for (var y = 16; y < h; y += 32) { x.fillStyle = c ? "rgba(90,55,20,.06)" : "#8c8c8c"; x.fillRect(0, y, w, 2); }
    x.fillStyle = c ? "#9E7238" : "#3a3a3a"; x.fillRect(0, 0, w, 4);
    x.fillStyle = c ? "rgba(255,236,200,.5)" : "#b0b0b0"; x.fillRect(0, 4, w, 1);
  }); },
  facade: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#D9DCD8" : "#9a9a9a"; x.fillRect(0, 0, w, h);
    for (var y = 16; y < h; y += 32) { x.fillStyle = c ? "rgba(0,0,0,.05)" : "#8c8c8c"; x.fillRect(0, y, w, 2); }
    x.fillStyle = c ? "#8E938F" : "#3a3a3a"; x.fillRect(0, 0, w, 4);
    x.fillStyle = c ? "rgba(255,255,255,.55)" : "#b0b0b0"; x.fillRect(0, 4, w, 1);
  }); },
  pierres: function (c) { return toile(256, 256, function (x, w, h) {
    x.fillStyle = c ? "#A99D88" : "#404040"; x.fillRect(0, 0, w, h);
    var r = hasard(31), y = 0;
    while (y < h) {
      var hh = 26 + r() * 22, px = -r() * 30;
      while (px < w) {
        var ww = 34 + r() * 46;
        x.fillStyle = c ? ["#CBBFA6", "#BFB196", "#D6CCB7", "#B3A68C", "#C9B79A", "#A9A08E"][Math.floor(r() * 6)] : ["#b0b0b0", "#c8c8c8", "#d8d8d8"][Math.floor(r() * 3)];
        x.beginPath(); if (x.roundRect) x.roundRect(px + 2, y + 2, ww - 4, hh - 4, 7); else x.rect(px + 2, y + 2, ww - 4, hh - 4); x.fill();
        px += ww;
      }
      y += hh;
    }
    if (c) grain(x, w, h, 3000, ["rgba(90,80,65,.35)", "rgba(255,255,255,.25)"], 1.5, 3);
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
    enduit: relief("enduit", [1, 1]), facade: relief("facade", [1, 1], 0xffffff, { roughness: 0.55, metalness: 0.15, bumpScale: 0.6 }), facadeMaison: relief("facadeMaison", [1, 1], 0xffffff, { roughness: 0.62, metalness: 0.08, bumpScale: 0.6 }), dedans: relief("blanc", [1, 1], 0xffffff, { roughness: 0.95, bumpScale: 0.3 }),
    tuiles: relief("tuiles", [1, 1], 0xffffff, { roughness: 0.8, bumpScale: 3 }),
    bac: new MeshStandardMaterial({ color: 0xA9502F, roughness: 0.5, metalness: 0.25 }),
    dessousBac: new MeshStandardMaterial({ color: 0xF2F2EE, roughness: 0.7, metalness: 0.1 }),
    alu: new MeshStandardMaterial({ color: 0x3B3F44, roughness: 0.42, metalness: 0.55 }),
    pvcBlanc: new MeshStandardMaterial({ color: 0xF1F1EC, roughness: 0.45, metalness: 0.05 }),
    zinc: new MeshStandardMaterial({ color: 0x45494E, roughness: 0.38, metalness: 0.6 }),
    vitre: new MeshPhysicalMaterial({ color: 0xB9D6E3, roughness: 0.04, metalness: 0.0, transparent: true, opacity: 0.32, envMapIntensity: 1.6, side: DoubleSide, depthWrite: false }),
    volet: relief("volet", [1, 1], 0xffffff, { roughness: 0.6, bumpScale: 1.5 }),
    voletBlanc: relief("voletBlanc", [1, 1], 0xffffff, { roughness: 0.55, bumpScale: 1.5 }),
    boisChene: relief("bois", [1, 1], 0xE2A862, { roughness: 0.6, bumpScale: 0.5 }),
    rainure: new MeshStandardMaterial({ color: 0x5E3E24, roughness: 0.8 }),
    rainureBlanc: new MeshStandardMaterial({ color: 0xCFCFC8, roughness: 0.6 }),
    rainureAlu: new MeshStandardMaterial({ color: 0x24272B, roughness: 0.6, metalness: 0.4 }),
    laqueBlanc: new MeshStandardMaterial({ color: 0xF4F4F0, roughness: 0.35, metalness: 0.1, side: DoubleSide }),
    laqueMaison: new MeshStandardMaterial({ color: 0xD09A58, roughness: 0.5, metalness: 0.1 }),
    laqueGris: new MeshStandardMaterial({ color: 0xCDD1CD, roughness: 0.45, metalness: 0.15 }),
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
    feuillesV: new MeshStandardMaterial({ vertexColors: true, roughness: 0.95 }),
    pierre: new MeshStandardMaterial({ color: 0xE6DDCB, roughness: 0.9 }),
    existant: relief("enduit", [1, 1], 0xC9C3B6, { roughness: 0.95 }),
    porte: relief("bois", [1, 1], 0x8A6A4A, { roughness: 0.7, bumpScale: 0.6 }),
    terrain: new MeshStandardMaterial({ vertexColors: true, map: texture("grain", [0.5, 0.5], true), bumpMap: texture("grain", [0.5, 0.5], false), bumpScale: 2, roughness: 0.97 }),
    roche: new MeshStandardMaterial({ vertexColors: true, map: texture("grain", [0.7, 0.7], true), bumpMap: texture("grain", [0.7, 0.7], false), bumpScale: 4, roughness: 0.92 }),
    lames: relief("lames", [1, 1], 0xffffff, { roughness: 0.8, bumpScale: 1 }),
    pierres: relief("pierres", [0.8, 0.8], 0xffffff, { roughness: 0.95, bumpScale: 2.5 }),
    pierresSeches: relief("pierres", [0.9, 0.9], 0x8C877E, { roughness: 1, bumpScale: 3 }),
    dalleGrise: relief("dalle", [2, 2], 0xA19C93, { roughness: 0.9, bumpScale: 0.8 }),
    fer: new MeshStandardMaterial({ color: 0x23272C, roughness: 0.45, metalness: 0.6 }),
    marche: new MeshStandardMaterial({ color: 0x3E454E, roughness: 0.55, metalness: 0.35 }),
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

/* ---------- V52 : les vrais profilés de l'acier (C, U, tubes creux, platines percées) ----------
   La pièce reste un « pavé » de 8 sommets (bas 0-3, haut 4-7, a de 0 vers 1, b de 0 vers 3) : le profil est posé dedans
   par interpolation, donc il suit aussi les coupes en biais et les rails en pente. Repère three : X = x, Y = z, Z = y. */
var PROFIL_ACIER = { basse: 1, montant: 1, jambage: 1, haute: 1, linteau: 1, potelet: 1, lambourde: 1, poteau: 1, poutre: 1, platine: 1 };
function dansPave(v, a, b, c) {
  var r = [0, 0, 0];
  for (var k = 0; k < 3; k++) {
    var bas = (1 - a) * (1 - b) * v[0][k] + a * (1 - b) * v[1][k] + a * b * v[2][k] + (1 - a) * b * v[3][k];
    var hau = (1 - a) * (1 - b) * v[4][k] + a * (1 - b) * v[5][k] + a * b * v[6][k] + (1 - a) * b * v[7][k];
    r[k] = (1 - c) * bas + c * hau;
  }
  return [r[0], r[2], r[1]];
}
function ecartP(p, q) { return Math.hypot(p[0] - q[0], p[1] - q[1], p[2] - q[2]); }
/* profils dans (w le long de l'âme, f le long des ailes), ouverts vers +f */
function profilC(W, F, t, l) { return [[0, 0], [W, 0], [W, F], [W - l, F], [W - l, F - t], [W - t, F - t], [W - t, t], [t, t], [t, F - t], [l, F - t], [l, F], [0, F]]; }
function profilU(W, F, t) { return [[0, 0], [W, 0], [W, F], [W - t, F], [W - t, t], [t, t], [t, F], [0, F]]; }
function cercleP(cx, cy, r, n) { var p = []; for (var i = 0; i < n; i++) { var a = -i / n * Math.PI * 2; p.push([cx + r * Math.cos(a), cy + r * Math.sin(a)]); } return p; }
function profilPiece(q) {
  var v = q.v, la = (ecartP(v[0], v[1]) + ecartP(v[3], v[2])) / 2, lb = (ecartP(v[0], v[3]) + ecartP(v[1], v[2])) / 2, lc = (ecartP(v[0], v[4]) + ecartP(v[2], v[6])) / 2;
  var L = [la, lb, lc], lg = q.t === "platine" ? 2 : L.indexOf(Math.max(la, lb, lc));
  var ax = [0, 1, 2].filter(function (k) { return k !== lg; });
  if (L[ax[0]] < L[ax[1]]) ax.reverse();
  var W = L[ax[0]], F = L[ax[1]], t = q.t, cont, trous = [], inv = false;
  if (W < 0.004 || F < 0.004) cont = [[0, 0], [W, 0], [W, F], [0, F]];
  else if (t === "montant" || t === "jambage" || t === "potelet") cont = profilC(W, F, 0.002, Math.min(0.015, F * 0.3));
  else if (t === "basse" || t === "linteau") cont = profilU(W, F, 0.002);
  else if (t === "haute") { cont = profilU(W, F, 0.002); inv = true; }
  else if (t === "lambourde") cont = profilU(W, F, 0.003);
  else if (t === "poteau" || t === "poutre") { var e = t === "poteau" ? 0.004 : 0.005; cont = [[0, 0], [W, 0], [W, F], [0, F]]; trous = [[[e, e], [e, F - e], [W - e, F - e], [W - e, e]]]; }
  else { cont = [[0, 0], [W, 0], [W, F], [0, F]]; if (t === "platine" && W > 0.15 && F > 0.15) trous = [cercleP(0.03, 0.03, 0.007, 16), cercleP(W - 0.03, 0.03, 0.007, 16), cercleP(W - 0.03, F - 0.03, 0.007, 16), cercleP(0.03, F - 0.03, 0.007, 16)]; }
  function P(p, u) { var s = [0, 0, 0]; s[ax[0]] = p[0] / W; s[ax[1]] = inv ? 1 - p[1] / F : p[1] / F; s[lg] = u; return dansPave(v, s[0], s[1], s[2]); }
  var pos = [];
  function face(a, b, c) { pos.push(a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]); }
  [cont].concat(trous).forEach(function (bo) {
    for (var i = 0; i < bo.length; i++) { var p = bo[i], n = bo[(i + 1) % bo.length], a0 = P(p, 0), b0 = P(n, 0), a1 = P(p, 1), b1 = P(n, 1); face(a0, b0, b1); face(a0, b1, a1); }
  });
  var tous = cont.concat.apply(cont.slice(), trous);
  var tris = ShapeUtils.triangulateShape(cont.map(function (p) { return new Vector2(p[0], p[1]); }), trous.map(function (h) { return h.map(function (p) { return new Vector2(p[0], p[1]); }); }));
  [0, 1].forEach(function (u) { tris.forEach(function (f) { face(P(tous[f[0]], u), P(tous[f[1]], u), P(tous[f[2]], u)); }); });
  var g = new BufferGeometry(); g.setAttribute("position", new Float32BufferAttribute(pos, 3)); g.computeVertexNormals();
  return g;
}
/* l'acier galvanisé (un léger moucheté) et l'acier peint des tubes */
function bruitAcier() {
  var r = hasard(11);
  var c = toile(256, 256, function (x, w, h) {
    x.fillStyle = "#c9cfd4"; x.fillRect(0, 0, w, h);
    for (var i = 0; i < w * h / 6; i++) { var k = r(); x.fillStyle = "rgba(" + (k > 0.5 ? "255,255,255," : "0,0,0,") + (r() * 0.09) + ")"; var s = 1 + r() * 3; x.fillRect(r() * w, r() * h, s, s); }
  });
  var t = new CanvasTexture(c); t.wrapS = t.wrapT = RepeatWrapping; t.colorSpace = SRGBColorSpace; return t;
}
/* dehors (ciel moins lumineux que le studio du dessin) : un peu moins de métal, sinon l'acier paraît noir */
function matieresAcier(dehors) {
  return { galva: new MeshStandardMaterial({ color: dehors ? 0xDDE2E6 : 0xC9CFD4, map: bruitAcier(), metalness: dehors ? 0.5 : 0.85, roughness: dehors ? 0.42 : 0.36, side: DoubleSide }),
    peint: new MeshStandardMaterial({ color: dehors ? 0x585E64 : 0x4A5056, metalness: dehors ? 0.3 : 0.45, roughness: 0.52, side: DoubleSide }) };
}
function estTube(t) { return t === "poteau" || t === "poutre" || t === "platine"; }

/* ---------- relief : petit bruit doux, toujours le même ---------- */
function bruit2(x, z) {
  function h(i, j) { var s = Math.sin(i * 127.1 + j * 311.7) * 43758.5453; return s - Math.floor(s); }
  var i = Math.floor(x), j = Math.floor(z), fx = x - i, fz = z - j, ux = fx * fx * (3 - 2 * fx), uz = fz * fz * (3 - 2 * fz);
  var a = h(i, j), b = h(i + 1, j), c = h(i, j + 1), e = h(i + 1, j + 1);
  return (a + (b - a) * ux + (c - a) * uz + (a - b - c + e) * ux * uz) * 2 - 1;
}
function fbm(x, z) { return bruit2(x, z) * 0.55 + bruit2(x * 2.1 + 5.3, z * 2.1) * 0.3 + bruit2(x * 4.3, z * 4.3 + 9.1) * 0.15; }
function adoucir(a, b, t) { t = Math.min(1, Math.max(0, (t - a) / (b - a))); return t * t * (3 - 2 * t); }

/* ---------- construction de la scène ---------- */
function construire(d, mat) {
  var A = d.A, B = d.B, H = d.H, Hf = d.Hf, M = d.maison && d.maison.visible ? d.maison : null, EPT = 0.1, EPM = 0.2;
  var tout = new Group(), murs = new Group(), toit = new Group(), dedans = new Group(), structure = new Group(), maison = new Group(), decor = new Group();
  tout.add(murs, toit, dedans, structure, maison, decor);
  var troncsG = [], feuillesG = [];
  function hauteur(k, u) { return k === "f" ? Hf : H + (Hf - H) * u / B; }
  var pente = Math.max(0, (H - Hf) / B);

  /* sol : pelouse plate, ou flanc de montagne (jardin d'un côté, rocher de l'autre) */
  var hg = M ? -M.dec : 0, hd = M ? M.l - M.dec : A;
  var tg = Math.min(-0.6, hg - 0.2), td = Math.max(A + 0.6, hd + 0.2), tp = B + 1.4;
  var montagne = d.decor === "montagne", cr = d.rocher === "g" ? "g" : "d", PROF = M ? (M.p >= 2 ? M.p : 8) : 0.3;
  if (montagne) { tg = 0; td = A; tp = B; }
  /* le vide (ravin) devant la terrasse : le sol s'arrête au bord, tombe de PRAV mètres presque à la verticale,
     le fond est plat sur LV mètres, puis l'autre rive remonte. u = distance depuis le bord (en mètres). */
  var RAVIN = d.ravin === "oui", PRAV = 10, LV = 13, bordR = tp + 0.25, finR = 34;
  function hRavin(u, n) {
    var h = -0.12 - PRAV * adoucir(0, 1.8, u) + n * 0.6 * adoucir(0.5, 3, u);
    if (u > LV) h += (PRAV - 1) * adoucir(LV, LV + 10, u) + Math.max(0, u - LV - 10) * 0.1;
    return h;
  }
  /* falaise en roche près du bord, puis fond de vallon boisé */
  var vertFond = new Color(0x445E2E);
  function teinteRavin(c, u, roche, y) {
    var f = adoucir(0.05, 0.5, u) * (1 - adoucir(2.2, 3.8, u));
    c.lerp(vertFond, adoucir(1.2, 4, u) * 0.7);
    c.lerp(roche, f);
    c.multiplyScalar(1 - 0.14 * f * (0.5 + 0.5 * Math.sin(y * 4.2))); /* strates de la roche */
  }
  var hauteurSol = function () { return -0.12; };
  if (!montagne) {
    var gz1 = RAVIN ? bordR : 36;
    var gazon = new Mesh(uvMetres(new PlaneGeometry(60, gz1 + 24).rotateX(-Math.PI / 2), 1), mat.herbe);
    gazon.material.map.repeat.set(1 / 3, 1 / 3); gazon.material.bumpMap.repeat.set(1 / 3, 1 / 3);
    gazon.position.set(A / 2, -0.12, (gz1 - 24) / 2); gazon.receiveShadow = true; decor.add(gazon);
    var dal = boite(td - tg, 0.12, tp, mat.dalle, (tg + td) / 2, -0.06, tp / 2, false); decor.add(dal);
    [[tg - 0.03, td + 0.03, tp + 0.03]].forEach(function (b) { decor.add(boite(b[1] - b[0], 0.14, 0.06, mat.pierre, (b[0] + b[1]) / 2, -0.05, b[2], false)); });
    if (RAVIN) {
      /* terrain du vide : une grille qui part du bord de la pelouse */
      var rx0 = A / 2 - 30, rx1 = A / 2 + 30, gR = new PlaneGeometry(rx1 - rx0, finR, Math.round((rx1 - rx0) / 0.5), Math.round(finR / 0.4)).rotateX(-Math.PI / 2).translate((rx0 + rx1) / 2, 0, bordR + finR / 2);
      var PR = gR.attributes.position, colR = [], cR = new Color(), hb1 = new Color(0x6E8A3E), hb2 = new Color(0x587631), rc1 = new Color(0x9C978C), rc2 = new Color(0x7E7A72);
      for (var ir = 0; ir < PR.count; ir++) {
        var xr = PR.getX(ir), zr = PR.getZ(ir), ur = zr - bordR, nr = fbm(xr * 0.33, zr * 0.33);
        var yr = hRavin(ur, nr); PR.setY(ir, yr);
        cR.copy(hb1).lerp(hb2, 0.5 + fbm(xr * 0.9 + 3, zr * 0.9) * 0.5);
        teinteRavin(cR, ur, new Color().copy(rc1).lerp(rc2, 0.5 + 0.5 * fbm(xr * 0.6, zr * 0.6 + 7)), yr);
        colR.push(cR.r, cR.g, cR.b);
      }
      gR.setAttribute("color", new Float32BufferAttribute(colR, 3)); gR.computeVertexNormals(); uvMetres(gR, 1);
      var terrainR = new Mesh(gR, mat.terrain); terrainR.receiveShadow = true; decor.add(terrainR);
    }
  } else hauteurSol = montagneSol();

  function montagneSol() {
    /* s : distance au-delà du mur de la maison, côté rocher (négatif côté jardin) */
    function cote(x) { return cr === "d" ? x - Math.max(hd, A) : Math.min(hg, 0) - x; }
    /* distance au mur de la pièce (là où partent la porte et l'escalier) : différente de cote(x) quand la maison dépasse la pièce côté rocher */
    function coteP(x) { return cr === "d" ? x - A : -x; }
    var sg = cr === "d" ? -1 : 1, eG = cr === "d" ? 0 : A, LP = 1.6, BAS = -1.2, NM = 7, GM = 0.28;
    /* côté rocher : l'escalier part de la porte et descend tout droit, face à la porte ; puis le chemin descend.
       côté jardin : un petit palier devant la porte, de plain-pied avec le jardin. */
    var sr = -sg, xR = cr === "d" ? A : 0, NE = 6, GE = 0.27, ME = (0 - BAS) / NE, LE = 1.0, FIN = NE * GE;
    function porteDe(m) { return (d.ouvertures || []).filter(function (o) { return o.mur === m && /porte/.test(o.type); })[0]; }
    var pR = porteDe(cr), pJ = porteDe(cr === "d" ? "g" : "d");
    var zc = pR ? Math.min(B - LE / 2 - 0.05, Math.max(LE / 2 + 0.05, pR.pos + pR.l / 2)) : B / 2, zd0 = zc - LE / 2, zd1 = zc + LE / 2;
    var zj0 = pJ ? Math.max(0, pJ.pos - 0.2) : 0, zj1 = pJ ? Math.min(B, pJ.pos + pJ.l + 0.2) : 0, LJ = 1.2;
    /* côté jardin, en hauteur (V38) : le jardin est à JH au-dessus de la terrasse, à côté et derrière la maison, tenu par un mur
       de pierres sèches ; un escalier de pierre part du palier et monte vers l'arrière, le long du pignon de la maison. */
    var JH = d.jardinHaut === "oui" ? 2.2 : 0, gab = M ? (cr === "d" ? Math.max(0, -hg) : Math.max(0, hd - A)) : 0;
    var uS0 = gab, uS1 = gab + 1.0, NJ = 12, GJ = 0.27, zS0 = pJ ? Math.max(0.6, zj0) : 0.6, zS1 = zS0 - NJ * GJ, zAv = 0.4, uFin = uS1 + 10;
    function uJ(x) { return (x - eG) * sg; }
    function enHaut(u, z) { return z < zAv && ((u > uS1 + 0.3 && u < uFin) || (u > uS0 - 0.05 && u <= uS1 + 0.3 && z < zS1)); }
    function chemin(s) { return s <= 0 ? -0.12 : s < FIN ? Math.max(BAS, -ME * s / GE) : BAS - (s - FIN) * 0.13; }
    function dansBande(z, m) { return z > zd0 - m && z < zd1 + m; }
    function jardin(x, z, n) {
      var h = -0.12 + n * 0.05;
      if (z < -PROF) h += (-PROF - z) * 0.55 + n * 0.35;
      if (z > tp + 0.25) h = (z < tp + 5 ? BAS + n * 0.12 : BAS - (z - tp - 5) * 0.45 + n * 0.3);
      return h;
    }
    function rocher(s, z, n) {
      var h = z >= 0 ? -0.15 - z * 0.3 + s * 0.42 + n * 0.45 : -0.15 + (-z) * 0.95 + s * 0.5 + n * 0.9;
      if (h > 0.4) { var q = h / 1.05, f = q - Math.floor(q); h = (Math.floor(q) + 0.25 * f + 0.75 * adoucir(0.45, 0.95, f)) * 1.05; }
      return Math.min(h, 14 + n);
    }
    function devantR(s, z, n) {
      var h = chemin(Math.max(0, s)), a = zd0 - 0.3 - z, b = z - zd1 - 0.3;
      if (a > 0) h += a * 1.5 + n * 0.45 * adoucir(0, 0.5, a);
      if (b > 0) h -= b * 0.42 - n * 0.3 * adoucir(0, 1, b);
      return h + n * 0.03;
    }
    /* avec le vide : au-delà du bord de la terrasse, le sol tombe (on garde le plus bas des deux près du bord) */
    function sol(x, z) {
      if (RAVIN && z > bordR) {
        var ur = z - bordR, hv = hRavin(ur, fbm(x * 0.33, z * 0.33));
        return ur > 3 ? hv : Math.min(sol0(x, bordR), hv);
      }
      return sol0(x, z);
    }
    function sol0(x, z) {
      var n = fbm(x * 0.33, z * 0.33), s = cote(x), sp = coteP(x), t = adoucir(-1.2, -0.2, z);
      var hr = rocher(s, z, n) * (1 - t) + devantR(sp, z, n) * t, w = adoucir(-0.3, 1.3, s) * (1 - t) + adoucir(-0.5, 0.15, sp) * t;
      var h = jardin(x, z, n) * (1 - w) + hr * w;
      if (x > tg - 0.1 && x < td + 0.1 && z > -0.1 && z < tp + 0.1) h = Math.min(h, -0.2);
      if (JH) {
        var u = uJ(x);
        if (enHaut(u, z)) h = Math.max(h, JH - 0.1 + n * 0.08);
        else if (u >= uFin && z < zAv) h = Math.max(h, JH - 0.1 + (u - uFin) * 0.35 + n * 0.3);
        else if (u > uS0 - 0.1 && u < uS1 + 0.35 && z >= zS1 - 0.1 && z < zS0 + 0.2) h = Math.min(h, -0.15);
      }
      if (pJ && (x - eG) * sg > -0.1 && (x - eG) * sg < LJ + 0.1 && z > zj0 - 0.1 && z < zj1 + 0.1) h = Math.min(h, -0.16);
      if (sp > -0.2 && sp < 10 && dansBande(z, 0.12)) h = sp < FIN ? Math.min(h, chemin(sp) - 0.12) : chemin(sp) - 0.06;
      return h;
    }
    /* le terrain : une grille de 35 cm, couleur d'herbe ou de roche */
    var x0 = (cr === "d" ? hg - 22 : hg - 18), x1 = (cr === "d" ? hd + 18 : hd + 22), z0 = -PROF - 28, z1 = tp + (RAVIN ? finR : 20);
    var nx = Math.round((x1 - x0) / 0.4), nz = Math.round((z1 - z0) / 0.4);
    var g = new PlaneGeometry(x1 - x0, z1 - z0, nx, nz).rotateX(-Math.PI / 2).translate((x0 + x1) / 2, 0, (z0 + z1) / 2);
    var P = g.attributes.position, col = [], c = new Color(), herbe = new Color(0x6E8A3E), herbe2 = new Color(0x587631), roc = new Color(0x9C978C), roc2 = new Color(0x7E7A72), mousse = new Color(0x6F7A4A), terre = new Color(0x8A7556);
    for (var i = 0; i < P.count; i++) {
      var x = P.getX(i), z = P.getZ(i), y = sol(x, z), s = cote(x), n = fbm(x * 0.9 + 3, z * 0.9), t = adoucir(-1.2, -0.2, z);
      var w = adoucir(0.0, 1.0, s) * ((1 - t) + t * adoucir(0.1, 0.7, zd0 - 0.3 - z + (s > 6 ? (s - 6) * 0.15 : 0)));
      P.setY(i, y);
      c.copy(herbe).lerp(herbe2, 0.5 + n * 0.5);
      if (z > tp + 0.25 && w < 0.5) c.lerp(terre, 0.25 + 0.2 * n);
      var cr2 = new Color().copy(roc).lerp(roc2, 0.5 + 0.5 * fbm(x * 0.6, z * 0.6 + 7));
      if (n > 0.35) cr2.lerp(mousse, (n - 0.35) * 1.4);
      c.lerp(cr2, w);
      if (RAVIN && z > bordR) teinteRavin(c, z - bordR, cr2, y);
      col.push(c.r, c.g, c.b);
    }
    g.setAttribute("color", new Float32BufferAttribute(col, 3)); g.computeVertexNormals(); uvMetres(g, 1);
    var terrain = new Mesh(g, mat.terrain); terrain.receiveShadow = true; decor.add(terrain);

    /* les blocs de rocher, côté rocher */
    var rr = hasard(77), blocs = [];
    function bloc(x, y, z, t, ecrase) {
      var gb = new IcosahedronGeometry(1, 3), pb = gb.attributes.position, v = new Vector3(), graine = rr() * 50;
      for (var k = 0; k < pb.count; k++) { v.fromBufferAttribute(pb, k); var f = 1 + 0.28 * fbm(v.x * 1.3 + graine, v.z * 1.3 + v.y * 1.7) - 0.18 * Math.abs(bruit2(v.x * 3.1 + graine, v.y * 3.7 + v.z * 2.3)); pb.setXYZ(k, v.x * f, v.y * Math.max(-0.6, Math.min(0.75, v.y)) / (v.y || 1) * f, v.z * f); }
      gb.scale(t * (0.9 + rr() * 0.5), t * (ecrase || 0.7), t * (0.9 + rr() * 0.5)); gb.rotateY(rr() * 6.28); gb.translate(x, y, z);
      gb.computeVertexNormals(); uvMetres(gb, 1);
      var teinte = new Color(0x9A958A).lerp(new Color(0x7A766E), rr()), cl = [];
      for (k = 0; k < gb.attributes.position.count; k++) cl.push(teinte.r, teinte.g, teinte.b);
      gb.setAttribute("color", new Float32BufferAttribute(cl, 3)); blocs.push(gb);
    }
    function versX(s) { return cr === "d" ? Math.max(hd, td - 0.6) + s : Math.min(hg, tg + 0.6) - s; }
    /* contre la maison, à l'arrière : elle paraît encastrée */
    for (var zz = -2.8; zz > -PROF - 4; zz -= 1.4) { var t1 = Math.min(1.2 + rr() * 1.0 + (-zz) * 0.07, -zz - 0.6), xb = versX(0.3 + rr() * 0.5); bloc(xb, sol(xb, zz) - t1 * 0.2, zz, t1, 0.8); }
    /* la falaise et les rochers plus loin */
    for (var k2 = 0; k2 < 46; k2++) {
      var sb = 0.8 + rr() * 10, zb = -PROF - 8 + rr() * (tp + PROF + 14), xb2 = versX(sb);
      var t2 = 0.7 + rr() * 1.6 + (zb < 0 ? (-zb) * 0.05 : 0);
      if (zb + t2 * 1.3 > -0.4 && sb - t2 * 1.3 < 1.0) continue;
      if (zb + t2 * 1.2 > zd0 - 0.5 && sb < 12) continue;
      bloc(xb2, sol(xb2, zb) - t2 * 0.3, zb, t2, 0.55 + rr() * 0.4);
    }
    var mb = new Mesh(mergeGeometries(blocs), mat.roche); mb.castShadow = mb.receiveShadow = true; decor.add(mb);

    /* la terrasse (sous la pièce), le mur de pierres dessous, le palier et l'escalier côté jardin */
    var deck = boite(A, 0.12, B, mat.lames, A / 2, -0.06, B / 2, false); decor.add(deck);
    var xa = cr === "d" ? x0 : -0.15, xb3 = cr === "d" ? A + 0.15 : x1;
    /* avec le vide, pas de mur de pierres devant : la pièce est au bord de la falaise */
    if (!RAVIN) { var mf = boite(xb3 - xa, 2.8, 0.3, mat.pierres, (xa + xb3) / 2, -1.4, B - 0.1, false); decor.add(mf); }
    var xs = cr === "d" ? A : 0, ms = boite(0.3, 2.8, B, mat.pierres, xs, -1.4, B / 2, false); decor.add(ms);
    /* côté jardin : le petit palier en pierre devant la porte */
    if (pJ) { var palier = boite(LJ, 0.14, zj1 - zj0, mat.dalle, eG + sg * LJ / 2, -0.07, (zj0 + zj1) / 2, false); palier.receiveShadow = true; decor.add(palier); }
    if (JH) {
      var xu = function (u) { return eG + sg * u; };
      /* le mur de pierres sèches : le long de l'escalier, puis devant le jardin */
      var m1 = boite(0.4, JH + 0.45, zAv + 0.4 - zS1, mat.pierresSeches, xu(uS1 + 0.2), (JH - 0.3) / 2 + 0.05, (zAv + 0.4 + zS1) / 2, false); decor.add(m1);
      var m2 = boite(uFin - uS1, JH + 0.45, 0.4, mat.pierresSeches, xu((uS1 + uFin) / 2), (JH - 0.3) / 2 + 0.05, zAv + 0.2, false); decor.add(m2);
      decor.add(boite(0.5, 0.08, zAv + 0.45 - zS1, mat.dalleGrise, xu(uS1 + 0.2), JH + 0.16, (zAv + 0.45 + zS1) / 2, false));
      decor.add(boite(uFin - uS1, 0.08, 0.5, mat.dalleGrise, xu((uS1 + uFin) / 2), JH + 0.16, zAv + 0.2, false));
      /* l'escalier de pierre, plein dessous */
      for (var k = 0; k < NJ; k++) {
        var hk = (k + 1) * JH / NJ, zk = zS0 - (k + 0.5) * GJ;
        var mk = boite(uS1 - uS0, hk + 0.15, GJ + 0.01, mat.pierresSeches, xu((uS0 + uS1) / 2), (hk - 0.15) / 2, zk, false); decor.add(mk);
        var dk = boite(uS1 - uS0 + 0.02, 0.05, GJ + 0.03, mat.dalleGrise, xu((uS0 + uS1) / 2), hk + 0.01, zk, false); decor.add(dk);
      }
      /* dans le jardin : des buissons taillés, un banc, un arbre */
      var rj = hasard(31), vert = new Color(0x6F9A3A), vert2 = new Color(0x4F7A2E);
      [[uS1 + 1.4, zAv - 0.9, 0.75], [uS1 + 3.2, zAv - 0.8, 0.6], [uS1 + 6.5, zAv - 1.0, 0.8], [uS1 + 8.6, -2.2, 0.9], [uS1 + 7.8, -5.5, 0.85], [uS1 + 2.6, -6.4, 0.95], [uS0 + 0.6, zS1 - 1.6, 0.7], [uS1 + 5.0, -7.0, 0.8]].forEach(function (b) {
        boule(b[2], 2, xu(b[0]), JH + b[2] * 0.85, b[1], vert.clone().lerp(vert2, rj()), 1.15);
      });
      var xb4 = xu(uS1 + 4.8), zb4 = -4.6;
      decor.add(boite(1.5, 0.05, 0.42, mat.bois, xb4, JH + 0.45, zb4, false)); decor.add(boite(1.5, 0.4, 0.05, mat.bois, xb4, JH + 0.75, zb4 - 0.2, false));
      [-0.65, 0.65].forEach(function (dx) { decor.add(boite(0.05, 0.45, 0.42, mat.fer, xb4 + dx, JH + 0.22, zb4, false)); });
      arbre(xu(uS1 + 9.2), -6.5, 1.15, JH - 0.1);
    }
    /* côté rocher : l'escalier face à la porte (limons en bois clair, marches grises ajourées, rampes noires) */
    var fers = [], bois = [], mar = [];
    function xs2(sv) { return xR + sr * sv; }
    function poteau(x, z, y0, y1, ep) { var gp = new BoxGeometry(ep || 0.04, y1 - y0, ep || 0.04); gp.translate(x, (y0 + y1) / 2, z); fers.push(gp); }
    function barre(xa, ya, za, xb, yb, zb, ep) {
      var v = new Vector3(xb - xa, yb - ya, zb - za), gl = new BoxGeometry(ep, ep, v.length()); gl.lookAt(v); gl.translate((xa + xb) / 2, (ya + yb) / 2, (za + zb) / 2); fers.push(gl);
    }
    [zd0, zd1].forEach(function (zl, i) {
      var zz = zl + (i ? -0.03 : 0.03), lg = Math.hypot(FIN, -BAS) + 0.2, gl = new BoxGeometry(0.06, 0.26, lg);
      gl.rotateX(Math.atan2(-BAS, FIN)); gl.rotateY(sr > 0 ? Math.PI / 2 : -Math.PI / 2); gl.translate(xs2(FIN / 2 - GE / 2), BAS / 2 - 0.02, zz); bois.push(gl);
      /* rampe : poteaux, barreaux, main courante */
      var zr = zl + (i ? 0.04 : -0.04), n = 14;
      for (var k = 0; k <= n; k++) {
        var sv = -0.02 + (FIN - 0.1) * k / n, yv = Math.max(BAS, -ME * (sv / GE + 0.5)) + 0.05;
        if (k % 7 === 0) poteau(xs2(sv), zr, yv - 0.1, yv + 0.95, 0.045); else poteau(xs2(sv), zr, yv + 0.06, yv + 0.88, 0.018);
      }
      var y0 = 0.05, y1 = Math.max(BAS, -ME * ((FIN - 0.12) / GE + 0.5)) + 0.05;
      barre(xs2(-0.02), y0 + 0.95, zr, xs2(FIN - 0.12), y1 + 0.95, zr, 0.045); barre(xs2(-0.02), y0 + 0.08, zr, xs2(FIN - 0.12), y1 + 0.08, zr, 0.03);
    });
    for (var k3 = 1; k3 < NE; k3++) { var gt = new BoxGeometry(GE + 0.03, 0.045, LE - 0.12); gt.translate(xs2((k3 - 0.5) * GE), -ME * k3 - 0.02, zc); mar.push(gt); }
    var mb2 = new Mesh(mergeGeometries(bois), mat.bois); mb2.castShadow = mb2.receiveShadow = true; decor.add(mb2);
    var mm2 = new Mesh(mergeGeometries(mar), mat.marche); mm2.castShadow = mm2.receiveShadow = true; decor.add(mm2);
    var mf2 = new Mesh(mergeGeometries(fers), mat.fer); mf2.castShadow = true; decor.add(mf2);
    /* le chemin qui descend, en dalles, au pied du rocher */
    var nc = 40, gch = new PlaneGeometry(LE + 0.2, 9, 1, nc).rotateX(-Math.PI / 2), pc = gch.attributes.position;
    /* (sens choisi pour que la face visible reste vers le haut, quel que soit le côté du rocher) */
    for (var ic = 0; ic < pc.count; ic++) { var sv2 = FIN - 0.15 + (4.5 - pc.getZ(ic)); pc.setXYZ(ic, xs2(sv2), chemin(Math.max(FIN, sv2)) + 0.03, zc + sr * pc.getX(ic)); }
    gch.computeVertexNormals(); uvMetres(gch, 1);
    var mch = new Mesh(gch, mat.dalle); mch.receiveShadow = true; decor.add(mch);

    /* la végétation : jardin, pente devant, haut de la falaise */
    function xj(t) { return cr === "d" ? tg - t : td + t; }
    [[xj(2.6), -1.5, 1.15], [xj(4.8), 2.2, 1.3], [xj(3.4), -PROF - 2.5, 1.4], [xj(7), -PROF + 1, 1.2], [xj(3.6), tp + 3.6, 1.5], [xj(-1.5), tp + 10, 1.6], [xj(5.5), tp + 4.5, 1.4], [xj(-6.5), tp + 9, 1.3]]
      .forEach(function (a) { arbre(a[0], a[1], a[2], sol(a[0], a[1])); });
    var rv = hasard(5);
    for (var b2 = 0; b2 < 14; b2++) { var sx = 3 + rv() * 9, zx = -PROF - 7 + rv() * 6, xx = versX(sx); arbre(xx, zx, 0.8 + rv() * 0.6, sol(xx, zx)); }
    for (b2 = 0; b2 < 22; b2++) {
      var bx = xj(LP + 0.5 + rv() * 8), bz = -PROF + rv() * (PROF + tp - 0.4);
      boule(0.4 + rv() * 0.3, 1, bx, sol(bx, bz) + 0.25, bz, new Color(0x557236).offsetHSL(0, 0, (rv() - 0.5) * 0.08), 0.8 + rv() * 0.6);
    }
    for (b2 = 0; b2 < 18; b2++) {
      var sx2 = 0.6 + rv() * 8, zx2 = -PROF - 6 + rv() * (PROF + 12), xx2 = versX(sx2); if (zx2 > -0.5 && sx2 < 2) continue; if (dansBande(zx2, 0.7) && sx2 < 10.5) continue;
      boule(0.25 + rv() * 0.3, 1, xx2, sol(xx2, zx2) + 0.1, zx2, new Color(0x5F7240), 0.6);
    }
    /* la forêt sur la pente : derrière la maison et côté jardin */
    for (b2 = 0; b2 < 70; b2++) {
      var fx = xj(-4 + rv() * 20), fz = -PROF - 24 + rv() * (PROF + 24 + tp + 10);
      if (adoucir(-0.3, 1.3, cote(fx)) > 0.35) continue;
      if (fz > -PROF - 1.5 && fz < tp + NM * GM + 1 && (cr === "d" ? fx > tg - LP - 1.2 : fx < td + LP + 1.2)) continue;
      arbre(fx, fz, 1.0 + rv() * 0.6, sol(fx, fz), 7);
    }
    /* au loin, les montagnes dans la brume */
    var montsG = [];
    [[-70, -60, 34, 26], [-25, -75, 40, 30], [30, -70, 36, 24], [75, -45, 30, 20], [-80, 5, 26, 16], [85, 10, 28, 18], [10, 80, 30, 12], [-50, 70, 26, 10]].forEach(function (a) {
      var cg = new SphereGeometry(1, 24, 12, 0, Math.PI * 2, 0, Math.PI / 2); cg.scale(a[2], a[3], a[2] * 0.8); cg.translate(A / 2 + a[0], -8, a[1]); montsG.push(cg);
    });
    var monts = new Mesh(mergeGeometries(montsG), new MeshBasicMaterial({ color: 0xA9BDB8, fog: false })); decor.add(monts);
    return sol;
  }

  /* panneau de bac acier imitation tuile, à plat : x de x0r à x1r, z de 0 à lc, y vers le haut */
  function geoBacTuile(x0r, x1r, lc) {
    var pasX = 0.25, pasS = 0.35, mont = 0.032, marche = 0.02, nx = Math.ceil((x1r - x0r) / 0.025), ss = [0];
    for (var s = pasS; s < lc - 0.001; s += pasS) ss.push(s - 0.0015, s);
    ss.push(lc);
    var pos = [], idx = [];
    for (var i = 0; i <= nx; i++) {
      var x = x0r + (x1r - x0r) * i / nx, onde = mont * (0.5 - 0.5 * Math.cos(2 * Math.PI * (x - x0r) / pasX));
      ss.forEach(function (s, j) { var fr = (s % pasS) / pasS; if (j > 0 && j % 2 === 1) fr = 1; pos.push(x, onde + marche * fr, s); });
    }
    var nj = ss.length;
    for (i = 0; i < nx; i++) for (var j = 0; j < nj - 1; j++) { var a = i * nj + j, b = a + nj; idx.push(a, a + 1, b, b, a + 1, b + 1); }
    var g = new BufferGeometry(); g.setAttribute("position", new Float32BufferAttribute(pos, 3)); g.setIndex(idx); g.computeVertexNormals();
    return g;
  }

  /* la maison : volume, fenêtres, volets, toit à deux pentes */
  if (M) {
    /* profondeur et hauteur au faîtage : celles saisies (V36), sinon 8 m et une pente de 32 % */
    var prof = M.p >= 2 ? M.p : 8, mh = M.h, x0 = hg, x1 = hd, L = x1 - x0;
    var corps = new Mesh(uvMetres(new BoxGeometry(L, mh, prof), 1), mat.enduit); corps.position.set((x0 + x1) / 2, mh / 2, -prof / 2); corps.castShadow = corps.receiveShadow = true; maison.add(corps);
    maison.add(boite(L + 0.04, 0.35, prof + 0.04, mat.pierre, (x0 + x1) / 2, 0.06, -prof / 2, false));
    var debord = 0.45, montee = M.faite > mh + 0.05 ? M.faite - mh : 0.32 * (prof / 2 + debord), ang = Math.atan2(montee, prof / 2 + debord), lp = Math.hypot(montee, prof / 2 + debord);
    /* toit en bac acier : le même panneau imitation tuile que la pièce (demande du 02/12/2026) */
    var bacM = d.toitMaison === "tole";
    if (bacM) {
      [-1, 1].forEach(function (s) {
        var pb = new Mesh(geoBacTuile(-(L + 0.6) / 2, (L + 0.6) / 2, lp), mat.bac); pb.rotation.order = "YXZ"; pb.rotation.set(ang, s > 0 ? 0 : Math.PI, 0);
        pb.position.set((x0 + x1) / 2, mh + montee + 0.06, -prof / 2); pb.castShadow = pb.receiveShadow = true; maison.add(pb);
      });
    }
    [-1, 1].forEach(function (s) {
      var pan = new Mesh(new BoxGeometry(L + 0.6, bacM ? 0.05 : 0.1, lp), bacM ? mat.bac : mat.tuiles);
      uvMetres(pan.geometry, bacM ? 1 : 1.1, false);
      pan.position.set((x0 + x1) / 2, mh + montee / 2 + 0.05, -prof / 2 + s * (prof / 2 + debord) / 2);
      pan.rotation.x = s * ang; pan.castShadow = pan.receiveShadow = true; maison.add(pan);
    });
    var faitage = new Mesh(new CylinderGeometry(0.09, 0.09, L + 0.6, 12), bacM ? new MeshStandardMaterial({ color: 0x8E4428, roughness: 0.5, metalness: 0.3 }) : mat.tuiles); faitage.rotation.z = Math.PI / 2; faitage.position.set((x0 + x1) / 2, mh + montee + 0.1, -prof / 2); maison.add(faitage);
    if (d.toitMaison === "tole") {
      var xc2 = d.rocher === "g" ? x0 + 0.35 : x1 - 0.35, ch = mh + montee + 1.0;
      maison.add(boite(0.55, ch, 0.7, mat.enduit, xc2, ch / 2, -prof * 0.62));
      maison.add(boite(0.65, 0.12, 0.8, new MeshStandardMaterial({ color: 0xA8452F, roughness: 0.8 }), xc2, ch + 0.06, -prof * 0.62));
    }
    [x0, x1].forEach(function (x) {
      var s = new Shape(); s.moveTo(-prof / 2, 0); s.lineTo(prof / 2, 0); s.lineTo(0, montee); s.closePath();
      var pg = new Mesh(uvMetres(new ExtrudeGeometry(s, { depth: 0.02, bevelEnabled: false }), 1), mat.enduit);
      pg.rotation.y = Math.PI / 2; pg.position.set(x - 0.01, mh, -prof / 2); pg.castShadow = true; maison.add(pg);
    });
    maison.add(boite(L + 0.6, 0.12, 0.25, mat.enduit, (x0 + x1) / 2, mh - 0.02, 0.12));
    M.ouv.forEach(function (o) {
      var u0 = x0 + o.pos, l = o.l, h = o.h, z0 = o.allege, xc = u0 + l / 2, cadre = 0.06, mMen = d.menuiserie === "blanc" ? mat.pvcBlanc : mat.alu;
      var g = new Group(); g.position.set(xc, z0, 0);
      var vit = new Mesh(new PlaneGeometry(l - 2 * cadre, h - 2 * cadre), o.type === "porte" ? mat.porte : mat.vitre); vit.position.set(0, h / 2, 0.02); g.add(vit);
      var fond = new Mesh(new PlaneGeometry(l, h), new MeshStandardMaterial({ color: 0x2b3138, roughness: 0.9 })); fond.position.set(0, h / 2, 0.003); g.add(fond);
      [[l, cadre, 0, cadre / 2], [l, cadre, 0, h - cadre / 2], [cadre, h, -l / 2 + cadre / 2, h / 2], [cadre, h, l / 2 - cadre / 2, h / 2]].forEach(function (b) { g.add(boite(b[0], b[1], 0.06, mMen, b[2], b[3], 0.03)); });
      if (o.type !== "porte") g.add(boite(cadre * 0.7, h, 0.05, mMen, 0, h / 2, 0.03));
      g.add(boite(l + 0.12, 0.05, 0.14, mat.pierre, 0, -0.025, 0.07));
      if (z0 >= 1.2) [-1, 1].forEach(function (s) {
        var v = new Mesh(uvMetres(new BoxGeometry(l / 2, h, 0.03), 1, true), d.volets === "blanc" ? mat.voletBlanc : mat.volet); v.position.set(s * (l / 2 + l / 4 + 0.04), h / 2, 0.03); v.castShadow = true; g.add(v);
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
  var finition = d.murs === "alu" ? null : d.fini === "bardage" ? "bardage" : d.fini === "panneau" ? "panneau" : "enduit";
  /* V43 : le nouveau sol (ossature) passe sous les murs ; les portes et fenêtres sont posées dessus */
  var SO = d.solNeuf > 0 ? d.solNeuf : 0, SOL_FINI = SO ? SO + 0.016 : 0.11;
  /* V44 : couleur des panneaux de façade (gris clair ou comme la maison) et de leurs coins et encadrements */
  var matFacade = d.teinteFacade === "maison" ? mat.facadeMaison : mat.facade;
  var matBordure = d.coinsFacade === "blanc" ? mat.laqueBlanc : d.coinsFacade === "anthracite" ? mat.zinc : d.teinteFacade === "maison" ? mat.laqueMaison : mat.laqueGris;
  ["g", "d", "f"].forEach(function (k) {
    if (!d.fermer[k]) {
      /* mur déjà là : un mur simple, sans ouverture */
      var c0 = cotes[k], L0 = k === "f" ? A : (d.fermer.f ? B - EPM : B), sg = k === "g" || k === "f" ? -1 : 1, sh = new Shape(), a0 = sg < 0 ? -L0 : 0, b0 = sg < 0 ? 0 : L0;
      sh.moveTo(a0, 0); sh.lineTo(b0, 0); sh.lineTo(b0, hauteur(k, Math.abs(b0)) ); sh.lineTo(a0, hauteur(k, Math.abs(a0))); sh.closePath();
      var mx = new Mesh(uvMetres(new ExtrudeGeometry(sh, { depth: EPM, bevelEnabled: false }).applyMatrix4(repere(k)), 1), mat.existant); mx.castShadow = mx.receiveShadow = true; murs.add(mx);
      return;
    }
    var c = cotes[k], L = k === "f" ? A : (d.fermer.f ? B - EPM : B), os = d.ouvertures.filter(function (o) { return o.mur === k; }).map(function (o) { return Object.assign({}, o, { allege: o.allege + SO }); });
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
      var ext = new Mesh(uvMetres(new ExtrudeGeometry(contour(), { depth: 0.03, bevelEnabled: false }).applyMatrix4(R), 1), finition === "bardage" ? mat.bois : finition === "panneau" ? matFacade : mat.enduit);
      var inte = new Mesh(uvMetres(new ExtrudeGeometry(contour(), { depth: EPM - 0.03, bevelEnabled: false }).applyMatrix4(new Matrix4().makeTranslation(0, 0, 0.03)).applyMatrix4(R), 1), mat.dedans);
      ext.castShadow = inte.castShadow = ext.receiveShadow = inte.receiveShadow = true; murs.add(ext, inte);
    }
    os.forEach(function (o) {
      var g = new Group(), u = c.u0(o.pos, o.l), l = o.l, h = o.h, cad = 0.065, ep = 0.07, wz = 0.07, mMen = d.menuiserie === "blanc" ? mat.pvcBlanc : mat.alu;
      var enBois = /porte/.test(o.type) && o.bois; if (enBois) mMen = mat.boisChene;
      function piece(lx, ly, x, y, mt) { g.add(boite(lx, ly, ep, mt || mMen, u + x, o.allege + y, wz + ep / 2)); }
      piece(l, cad, l / 2, cad / 2); piece(l, cad, l / 2, h - cad / 2); piece(cad, h, cad / 2, h / 2); piece(cad, h, l - cad / 2, h / 2);
      var n = o.type === "baie" ? (l >= 3 ? 3 : 2) : o.type === "fenetre" ? (l > 1 ? 2 : 1) : 1;
      for (var i = 1; i < n; i++) piece(cad * 1.3, h, l * i / n, h / 2);
      if (o.type === "porte") { var pl = new Mesh(uvMetres(new BoxGeometry(l - 2 * cad, h - cad, 0.045), 1), mMen); pl.position.set(u + l / 2, o.allege + h / 2, wz + ep / 2); g.add(pl);
        /* porte pleine : quatre rainures verticales, d'un ton plus foncé */
        var mRain = enBois ? mat.rainure : d.menuiserie === "blanc" ? mat.rainureBlanc : mat.rainureAlu;
        for (var rn = 1; rn <= 4; rn++) g.add(boite(0.008, h - cad - 0.3, 0.05, mRain, u + cad + (l - 2 * cad) * rn / 5, o.allege + h / 2, wz + ep / 2 + 0.001)); }
      else { var v = new Mesh(new PlaneGeometry(l - 2 * cad, h - 2 * cad), mat.vitre); v.position.set(u + l / 2, o.allege + h / 2, wz + ep / 2); v.castShadow = false; g.add(v); }
      if (o.type === "porte" || o.type === "portev") { var poi = boite(0.03, 0.2, 0.05, mat.zinc, u + (sens < 0 ? l * 0.12 : l * 0.88), o.allege + 1.0, wz + ep + 0.02); g.add(poi); }
      g.add(boite(l + 0.04, 0.035, 0.24, mMen, u + l / 2, o.allege - 0.0175 + (o.type === "fenetre" ? 0 : 0.01), 0.04));
      if (finition === "panneau") {
        /* les encadrements en tôle pliée autour de l'ouverture, sur la face dehors */
        var eb = 0.07;
        g.add(boite(l + 2 * eb, eb, 0.012, matBordure, u + l / 2, o.allege + h + eb / 2, -0.006));
        g.add(boite(eb, h + eb, 0.012, matBordure, u - eb / 2, o.allege + (h + eb) / 2, -0.006));
        g.add(boite(eb, h + eb, 0.012, matBordure, u + l + eb / 2, o.allege + (h + eb) / 2, -0.006));
      }
      g.children.forEach(function (m) { m.castShadow = m.material !== mat.vitre; });
      g.applyMatrix4(R); murs.add(g);
    });
  });

  /* V44 : cornières d'angle (25 cm de chaque côté) aux deux coins de devant */
  if (finition === "panneau" && d.fermer.f) {
    var hc = hauteur("f", 0), lc0 = 0.25, ec = 0.012;
    [[0, -1], [A, 1]].forEach(function (cn) {
      if (!d.fermer[cn[1] < 0 ? "g" : "d"]) return;
      var x = cn[0], sx = cn[1];
      murs.add(boite(lc0, hc, ec, matBordure, x - sx * lc0 / 2, hc / 2, B + ec / 2));
      murs.add(boite(ec, hc, lc0, matBordure, x + sx * ec / 2, hc / 2, B - lc0 / 2));
    });
  }
  /* sol intérieur */
  if (d.sol) {
    var sl = boite(A - 2 * EPM + 0.02, SOL_FINI, B - (d.fermer.f ? EPM : 0), mat.parquet, A / 2, SOL_FINI / 2, (B - (d.fermer.f ? EPM : 0)) / 2, false);
    dedans.add(sl);
  }

  /* aménagement (V41) */
  if (d.amenagement && d.amenagement !== "non") {
    dedans.add(amenager(d.amenagement, { x0: d.fermer.g ? EPM : 0.05, x1: A - (d.fermer.d ? EPM : 0.05), z0: 0, z1: B - (d.fermer.f ? EPM : 0.05) }, ouverturesPiece(d), d.sol ? SOL_FINI : 0,
      function (z) { return H + (Hf - H) * z / B - 0.25; }, false));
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
    /* rives, bord avant et solin : anthracite, blancs ou couleur du toit ; gouttière et descente : anthracite ou blanches */
    var mBord = d.bordToit === "blanc" ? mat.laqueBlanc : d.bordToit === "tuile" ? mat.bac : mat.zinc, mGout = d.gouttiere === "blanc" ? mat.laqueBlanc : mat.zinc;
    [x0r - 0.01, x1r + 0.01].forEach(function (x) {
      var r = new Mesh(new BoxGeometry(0.03, EPT + 0.06, lc), mBord); r.rotation.x = ang2; r.position.set(x, za - EPT / 2 - lc / 2 * sinA + 0.02, lc / 2 * cosA); r.castShadow = true; toit.add(r);
    });
    var zb = za - lc * sinA;
    toit.add(boite(x1r - x0r + 0.06, EPT + 0.04, 0.03, mBord, (x0r + x1r) / 2, zb - EPT / 2 + 0.01, y1 + 0.01));
    var gout = new Mesh(new CylinderGeometry(0.075, 0.075, x1r - x0r + 0.1, 20, 1, true, Math.PI / 2, Math.PI), mGout); gout.material.side = DoubleSide;
    gout.rotation.z = Math.PI / 2; gout.position.set((x0r + x1r) / 2, zb - EPT - 0.02, y1 + 0.09); gout.castShadow = true; toit.add(gout);
    var desc = new Mesh(new CylinderGeometry(0.04, 0.04, zb - EPT - 0.1, 14), mGout); desc.position.set(x1r + 0.0, (zb - EPT - 0.1) / 2, y1 + 0.09); desc.castShadow = true; toit.add(desc);
    toit.add(boite(x1r - x0r + 0.06, 0.18, 0.04, mBord, (x0r + x1r) / 2, za + 0.1, 0.03));
    /* poutre et appui visibles dedans */
    if (d.fermer.f) { var pt = boite(A - 2 * EPM, 0.22, 0.12, d.acier ? mat.acier : mat.lamelle, A / 2, Hf - 0.11, B - EPM - 0.06); uvMetres(pt.geometry, 1, true); dedans.add(pt); }
  }

  /* décor : olivier, haie */
  function boule(rayon, detail, x, y, z, teinte, sy) {
    var f = new IcosahedronGeometry(rayon, detail); if (sy) f.scale(1, sy, 1); f.translate(x, y, z);
    var cl = []; for (var k = 0; k < f.attributes.position.count; k++) cl.push(teinte.r, teinte.g, teinte.b);
    f.setAttribute("color", new Float32BufferAttribute(cl, 3)); feuillesG.push(f);
  }
  /* un arbre : un tronc et des boules de feuillage ; nb petit = arbre lointain, plus simple */
  function arbre(x, z, t, y0, nb) {
    var y = y0 === undefined ? -0.12 : y0, r = hasard(Math.round(x * 100 + z * 7) + 99), tr = new CylinderGeometry(0.09 * t, 0.16 * t, 1.6 * t, 6);
    tr.rotateZ(0.08); tr.translate(x, y + 0.8 * t, z); troncsG.push(tr);
    var teinte = new Color(0x7A8A58).lerp(new Color(0x4F6A33), r());
    for (var i = 0; i < (nb || 16); i++) boule((0.32 + r() * 0.28) * t * (nb ? 1.6 : 1), nb ? 1 : 2, x + (r() - 0.5) * (nb ? 1.3 : 1.7) * t, y + (nb ? 1.25 + r() * 1.1 : 1.65 + r() * 1.0) * t, z + (r() - 0.5) * (nb ? 1.2 : 1.5) * t, teinte.clone().offsetHSL(0, 0, (r() - 0.5) * 0.07));
  }
  if (!montagne) {
    arbre(td + 3.6, B + 0.6, 1.2); arbre(tg - 3.2, RAVIN ? B + 0.2 : B + 3.5, 1.05); arbre(tg - 4.5, -3, 1.3);
    var r2 = hasard(42);
    for (var hx = tg - 6; hx < td + 6; hx += 0.7) { var bu = new Mesh(new IcosahedronGeometry(0.55 + r2() * 0.15, 1), mat.haie); bu.position.set(hx, 0.35, -prof3() - 4); bu.scale.y = 1.4; bu.castShadow = true; decor.add(bu); }
  }
  if (RAVIN) {
    /* la forêt au fond du vide et sur l'autre rive : grands arbres simples, posés sur le sol du vide */
    var rg = hasard(23), qx0 = (montagne ? hg - 20 : A / 2 - 28), qx1 = (montagne ? hd + 20 : A / 2 + 28);
    for (var q = 0; q < 70; q++) {
      var qx = qx0 + rg() * (qx1 - qx0), qu = 2.4 + rg() * 30, qz = bordR + qu;
      arbre(qx, qz, 2.0 + rg() * 1.4, hRavin(qu, fbm(qx * 0.33, qz * 0.33)), 7);
    }
  }
  function prof3() { return M ? (M.p >= 2 ? M.p : 8) : 2; }
  if (troncsG.length) { var mt = new Mesh(mergeGeometries(troncsG), mat.tronc); mt.castShadow = true; decor.add(mt); }
  if (feuillesG.length) { var mfe = new Mesh(mergeGeometries(feuillesG), mat.feuillesV); mfe.castShadow = true; mfe.receiveShadow = true; decor.add(mfe); }

  /* structure : pièces de l'ossature, bois ou acier ; une pièce = un objet, pour la toucher */
  if (d.structure && d.structure.length) {
    var parCouleur = {};
    function matPiece(q) {
      if (q.neuve && q.t !== "verre") return parCouleur.neuve = parCouleur.neuve || new MeshStandardMaterial({ map: mat.bois.map, color: 0xF3BE38, emissive: 0x4a3300, roughness: 0.6, metalness: d.acier && q.t !== "solive" ? 0.4 : 0 });
      /* V43 : le toit déjà posé (toit d'abord) reste très léger, pour voir la suite dessous */
      if (q.faite && q.t === "couverture") return parCouleur.couvFaite = parCouleur.couvFaite || new MeshStandardMaterial({ color: 0xB9C6D3, roughness: 0.5, metalness: 0.3, transparent: true, opacity: 0.28, depthWrite: false });
      if (q.faite) return parCouleur.faite = parCouleur.faite || new MeshStandardMaterial({ color: 0xB9C6D3, roughness: 0.5, metalness: d.acier ? 0.5 : 0, transparent: true, opacity: 0.75 });
      if (q.t === "cadre") return d.menuiserie === "blanc" ? mat.pvcBlanc : mat.alu; if (q.t === "verre") return mat.vitre; if (q.t === "osb") return mat.osb; if (q.t === "gouttiere") return d.gouttiere === "blanc" ? mat.laqueBlanc : mat.zinc;
      if (q.t === "couverture") return parCouleur.couv = parCouleur.couv || new MeshStandardMaterial({ color: 0xA9502F, roughness: 0.5, metalness: 0.2, transparent: true, opacity: d.voirOsb ? 0.85 : 0.35, depthWrite: !!d.voirOsb });
      var cle = (q.couleur || "#D9B47A") + (d.acier && q.t !== "solive" ? "a" : "b");
      if (!parCouleur[cle]) {
        var teinte = new Color(q.couleur || "#D9B47A");
        parCouleur[cle] = d.acier && q.t !== "solive" ? new MeshStandardMaterial({ color: teinte.lerp(new Color(0xffffff), 0.15), roughness: 0.38, metalness: 0.7 })
          : new MeshStandardMaterial({ map: mat.bois.map, bumpMap: mat.bois.bumpMap, bumpScale: 0.8, color: teinte.lerp(new Color(0xffffff), 0.35), roughness: 0.85 });
      }
      return parCouleur[cle];
    }
    var MA = d.realiste ? matieresAcier(true) : null;
    d.structure.forEach(function (q) {
      if ((q.t === "osb" || q.t === "couverture") && !d.voirOsb) return;
      var v = q.v.map(function (p) { return [p[0], p[2], p[1]]; }), F = [[0, 3, 2, 1], [4, 5, 6, 7], [0, 1, 5, 4], [1, 2, 6, 5], [2, 3, 7, 6], [3, 0, 4, 7]], pts = [];
      /* V52 : en acier, les vrais profilés ; vue « comme en vrai » : galvanisé et tubes peints */
      if (d.acier && PROFIL_ACIER[q.t]) {
        var gp = uvMetres(profilPiece(q), 0.6), mp = MA && !q.neuve && !q.faite ? (estTube(q.t) ? MA.peint : MA.galva) : matPiece(q);
        if (!MA) mp = parCouleur["ds" + mp.uuid] || (parCouleur["ds" + mp.uuid] = Object.assign(mp.clone(), { side: DoubleSide }));
        var mq = new Mesh(gp, mp); mq.castShadow = mq.receiveShadow = true;
        var lgp = Math.max(ecartP(v[0], v[1]), ecartP(v[0], v[3]), ecartP(v[0], v[4]), ecartP(v[3], v[7]));
        mq.userData = { nom: q.nom || "", long: lgp, txt: q.txt || "" };
        structure.add(mq); return;
      }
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
      var me = new Mesh(g, MA && q.t === "sol" ? mat.osb : matPiece(q)); me.castShadow = q.t !== "verre" && q.t !== "couverture"; me.receiveShadow = true;
      if (q.t === "verre") me.renderOrder = 2;
      function ecart(i, j) { return Math.hypot(v[j][0] - v[i][0], v[j][1] - v[i][1], v[j][2] - v[i][2]); }
      var lg = Math.max(ecart(0, 1), ecart(0, 3), ecart(0, 4), ecart(3, 7));
      me.userData = { nom: q.nom || "", long: lg, txt: q.txt || "" };
      structure.add(me);
    });
  }
  /* les ombres */
  tout.traverse(function (o) { if (o.isMesh && o.material === mat.vitre) { o.castShadow = false; o.renderOrder = 2; } });
  /* en montagne : on recule et on décale vers le rocher, pour voir l'escalier et le chemin */
  var cadreM = montagne && M ? { c: new Vector3((Math.min(0, hg) + Math.max(A, hd)) / 2 + (cr === "d" ? 1.6 : -1.6), (M.h + 1.6) * 0.42, B * 0.3 - 1.0), r: Math.max(Math.max(A, hd) - Math.min(0, hg), M.h + 1.6, B + 3) * 1.0 } : null;
  return { cadreM: cadreM, tout: tout, murs: murs, toit: toit, dedans: dedans, structure: structure, maison: maison, decor: decor, centre: new Vector3(A / 2, Math.max(H, Hf) * 0.45, B / 2), cadre: M ? { c: new Vector3((Math.min(0, hg) + Math.max(A, hd)) / 2, (M.h + 1.6) * 0.42, B * 0.35 - 1), r: Math.max(Math.max(A, hd) - Math.min(0, hg), M.h + 1.6, B + 3) * 0.62 } : { c: new Vector3(A / 2, Math.max(H, Hf) * 0.45, B / 2), r: Math.max(A, B, H) * 0.7 } };
}

/* ---------- mise en route ---------- */
function monter(el, d, options) {
  options = options || {};
  /* hauteur : fixée, ou celle du cadre en plein écran (V28), sinon 0,86 × la largeur */
  function hauteurPour(l) { if (options.hauteur) return options.hauteur; var pl = el.closest && el.closest(".plein"); return pl && el.clientHeight > 80 ? el.clientHeight : Math.round(l * 0.86); }
  var largeur = el.clientWidth || 340, hauteurV = hauteurPour(largeur);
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
  /* V43 : options.cadre = { c: [x, profondeur, hauteur], r } impose le cadrage (une étape du chantier) */
  var cadreImpose = options.cadre ? { c: new Vector3(options.cadre.c[0], options.cadre.c[2], options.cadre.c[1]), r: options.cadre.r } : null;
  function regarder(angle, haut, dist) {
    var cad = cadreImpose || (mode === "facade" && s.cadreM) || s.cadre, t = angle * Math.PI / 180, f = haut * Math.PI / 180, cc = cad.c, D2 = dist || cad.r / Math.tan(cam.fov / 2 * Math.PI / 180) / Math.min(1, cam.aspect) * 1.18;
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
      etiq.textContent = choisie.userData.txt || choisie.userData.nom + (choisie.userData.long > 0.05 ? " · " + choisie.userData.long.toFixed(2).replace(".", ",") + " m" : "");
      etiq.hidden = false;
    } else etiq.hidden = true;
    afficher();
  });
  /* cotes posées sur la scène */
  var cotesEl = (options.cotes || []).map(function (c) {
    var e = document.createElement("span"); e.className = "cote3d" + (c.cls ? " " + c.cls : ""); e.textContent = c.t; el.appendChild(e);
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
    var l = el.clientWidth || largeur, h = hauteurPour(l);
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
/* ---------- aménager la nouvelle pièce (V41) : des idées de meubles, simples, posés sans gêner les portes ----------
   style : "salon" | "repas" | "jardin". Z = {x0, x1, z0 (côté maison), z1 (côté devant)}, y0 = niveau du sol fini.
   ouv = {g, d, f, m} : listes {a, b, bas} (g, d le long de Z ; f, m le long de X ; m = mur de la maison). hPl(z) = hauteur du plafond. */
function amenager(style, Z, ouv, y0, hPl, coupe) {
  var G = new Group(), cache = {};
  function mt(c, r, met) { var k = c + "|" + (r || 0.8) + "|" + (met || 0); return cache[k] || (cache[k] = new MeshStandardMaterial({ color: c, roughness: r || 0.8, metalness: met || 0 })); }
  var TISSU = 0xD5CCBE, BLEU = 0x4D6A8C, CHENE = 0xB98A55, NOYER = 0x6E4F35, NOIR = 0x2E3236, ROTIN = 0xC9A26B, TERRE = 0xB8673E, BLANC = 0xEDEBE6;
  var VERTS = [0x4E7D3A, 0x5E9445, 0x3F6B33, 0x6FA352];
  function b(g, lx, ly, lz, c, x, y, z, r) { var m = new Mesh(new BoxGeometry(lx, ly, lz), typeof c === "number" ? mt(c, r) : c); m.position.set(x, y, z); m.castShadow = m.receiveShadow = true; g.add(m); return m; }
  function cyl(g, r1, r2, h, c, x, y, z, n) { var m = new Mesh(new CylinderGeometry(r1, r2, h, n || 20), typeof c === "number" ? mt(c) : c); m.position.set(x, y, z); m.castShadow = m.receiveShadow = true; g.add(m); return m; }
  /* place un meuble (dessiné face vers +Z, centré sur 0) en x, z, tourné de rot degrés */
  function poser(g, x, z, rot) { g.position.set(x, y0, z); g.rotation.y = (rot || 0) * Math.PI / 180; G.add(g); return g; }
  /* le mur k est-il libre entre a et b, jusqu'à la hauteur h ? */
  function libre(k, a, c, h) { return !(ouv[k] || []).some(function (o) { return o.b > a + 0.02 && o.a < c - 0.02 && o.bas < h; }); }
  /* le plus long morceau libre du mur k (jusqu'à h), entre lo et hi */
  function morceau(k, lo, hi, h) {
    var o = (ouv[k] || []).filter(function (w) { return w.bas < h; }).sort(function (p, q) { return p.a - q.a; }), u = lo, best = [lo, lo];
    o.forEach(function (w) { if (w.a - u > best[1] - best[0]) best = [u, Math.min(w.a, hi)]; u = Math.max(u, w.b); });
    if (hi - u > best[1] - best[0]) best = [u, hi];
    return best;
  }
  function fauteuil(c, l) {
    var g = new Group(); l = l || 0.82;
    b(g, l, 0.26, 0.8, c, 0, 0.2, 0); b(g, l - 0.3, 0.14, 0.62, mt(c, 0.95), 0, 0.39, 0.06);
    b(g, l, 0.44, 0.2, c, 0, 0.5, -0.3); b(g, 0.15, 0.3, 0.8, c, -l / 2 + 0.075, 0.43, 0); b(g, 0.15, 0.3, 0.8, c, l / 2 - 0.075, 0.43, 0);
    [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(function (q) { cyl(g, 0.02, 0.015, 0.07, NOYER, q[0] * (l / 2 - 0.06), 0.035, q[1] * 0.33, 8); });
    return g;
  }
  function coussins(g, l, c) { for (var i = 0; i < 2; i++) b(g, 0.38, 0.32, 0.1, c, (i ? 1 : -1) * (l / 2 - 0.4), 0.56, -0.17).rotation.x = -0.25; }
  function tableRonde(r, h, cTop, cPied) {
    var g = new Group(); cyl(g, r, r, 0.035, cTop, 0, h - 0.018, 0, 32); cyl(g, 0.035, 0.035, h - 0.05, cPied, 0, (h - 0.05) / 2 + 0.02, 0, 10); cyl(g, r * 0.55, r * 0.6, 0.03, cPied, 0, 0.015, 0, 24); return g;
  }
  function tapis(l, p, c, bord) { var g = new Group(); b(g, l, 0.012, p, bord, 0, 0.006, 0, 1); b(g, l - 0.16, 0.014, p - 0.16, c, 0, 0.007, 0, 1); return g; }
  function plante(h, cPot) {
    var g = new Group(), r = 0.13 + h * 0.06;
    cyl(g, r, r * 0.78, r * 1.5, cPot || TERRE, 0, r * 0.75, 0, 18); cyl(g, r * 0.9, r * 0.9, 0.02, 0x4A3A2C, 0, r * 1.5 - 0.01, 0, 18);
    var n = h > 0.9 ? 6 : 4;
    for (var i = 0; i < n; i++) {
      var a = i * 2.4, rr = 0.12 + h * 0.13, f = new Mesh(new IcosahedronGeometry(rr, 1), mt(VERTS[i % VERTS.length], 0.9));
      f.position.set(Math.cos(a) * rr * 0.6, r * 1.5 + (h - r * 1.5) * (0.35 + 0.6 * i / n), Math.sin(a) * rr * 0.6); f.scale.y = 1.25; f.castShadow = true; g.add(f);
    }
    if (h > 0.9) cyl(g, 0.02, 0.025, h * 0.6, 0x5B4632, 0, r * 1.5 + h * 0.25, 0, 6);
    return g;
  }
  function lampadaire() {
    var g = new Group(); cyl(g, 0.15, 0.17, 0.03, NOIR, 0, 0.015, 0); cyl(g, 0.012, 0.012, 1.45, NOIR, 0, 0.75, 0, 8);
    var ab = cyl(g, 0.15, 0.22, 0.26, new MeshStandardMaterial({ color: 0xF3EAD8, roughness: 0.9, emissive: 0x6B5A3A, emissiveIntensity: 0.25 }), 0, 1.5, 0, 24); ab.castShadow = false; return g;
  }
  function chaise(c, cAssise) {
    var g = new Group(); b(g, 0.44, 0.04, 0.44, cAssise || c, 0, 0.46, 0); b(g, 0.44, 0.42, 0.035, c, 0, 0.7, -0.205);
    [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(function (q) { b(g, 0.035, 0.44, 0.035, c, q[0] * 0.2, 0.22, q[1] * 0.2); });
    return g;
  }
  function tableRect(l, p, c) {
    var g = new Group(); b(g, l, 0.04, p, c, 0, 0.74, 0, 0.6);
    [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(function (q) { b(g, 0.06, 0.72, 0.06, c, q[0] * (l / 2 - 0.08), 0.36, q[1] * (p / 2 - 0.08)); });
    return g;
  }
  function buffet(l, h) {
    var g = new Group(), n = Math.max(2, Math.round(l / 0.5));
    b(g, l, h - 0.1, 0.42, NOYER, 0, 0.1 + (h - 0.1) / 2, 0, 0.6); b(g, l + 0.02, 0.025, 0.44, CHENE, 0, h + 0.012, 0, 0.5);
    for (var i = 1; i < n; i++) b(g, 0.008, h - 0.16, 0.01, 0x4A3524, -l / 2 + i * l / n, 0.1 + (h - 0.1) / 2, 0.212);
    [[-1, -1], [1, -1], [-1, 1], [1, 1]].forEach(function (q) { cyl(g, 0.018, 0.012, 0.1, NOIR, q[0] * (l / 2 - 0.05), 0.05, q[1] * 0.16, 8); });
    return g;
  }
  function etagere(l, h, p) {
    var g = new Group(), n = Math.max(2, Math.round(h / 0.36)), cl = [0x8C3B2E, 0x2F4A6B, 0xC9A646, 0x5E7A4A, 0xE8E2D4, 0x7A5C8E];
    b(g, 0.025, h, p, CHENE, -l / 2, h / 2, 0); b(g, 0.025, h, p, CHENE, l / 2, h / 2, 0);
    for (var i = 0; i <= n; i++) {
      var y = 0.04 + i * (h - 0.06) / n; b(g, l, 0.025, p, CHENE, 0, y, 0);
      if (i < n) for (var x = -l / 2 + 0.06, k = i * 3; x < l / 2 - 0.1; k++) { var w = 0.025 + (k * 7 % 5) * 0.008, hh = 0.2 + (k * 5 % 4) * 0.025; if ((k + i) % 5 === 4) { x += 0.12; continue; } b(g, w, hh, p * 0.75, cl[k % cl.length], x + w / 2, y + 0.0125 + hh / 2, 0.01); x += w + 0.004; }
    }
    return g;
  }
  function suspension(z, x) {
    if (coupe) return; var g = new Group(), ht = hPl(z), yl = Math.max(1.85, ht - 0.75);
    cyl(g, 0.004, 0.004, ht - yl, NOIR, 0, yl + (ht - yl) / 2, 0, 4);
    var ab = cyl(g, 0.05, 0.24, 0.2, new MeshStandardMaterial({ color: 0x1F2C3F, roughness: 0.5, metalness: 0.3, side: DoubleSide }), 0, yl - 0.1, 0, 24); ab.castShadow = false;
    poser(g, x, z, 0);
  }
  function jardiniere(l) {
    var g = new Group(); b(g, l, 0.32, 0.3, 0x8A8F8C, 0, 0.16, 0, 0.9);
    for (var x = -l / 2 + 0.14; x < l / 2 - 0.08; x += 0.2) { var f = new Mesh(new IcosahedronGeometry(0.13, 1), mt(VERTS[Math.round(x * 10 + 20) % VERTS.length], 0.9)); f.position.set(x, 0.42, (Math.round(x * 10) % 2) * 0.04); f.scale.y = 1.1; f.castShadow = true; g.add(f); }
    return g;
  }
  function banc(l, c, cCoussin) { var g = new Group(); b(g, l, 0.06, 0.42, c, 0, 0.42, 0, 0.6); [-1, 1].forEach(function (q) { b(g, 0.06, 0.4, 0.38, c, q * (l / 2 - 0.05), 0.2, 0); }); if (cCoussin) b(g, l - 0.06, 0.07, 0.38, cCoussin, 0, 0.485, 0, 0.95); return g; }

  var L = Z.x1 - Z.x0, P = Z.z1 - Z.z0, cx = (Z.x0 + Z.x1) / 2, avant = Z.z1, fond = Z.z0;
  if (L < 1.6 || P < 1.6) return G;
  /* bande de passage le long de la maison (entre les portes) : on n'y met rien de gros */
  var zMeubles = Math.max(fond + Math.min(1.35, P * 0.45), avant - 1.4);
  if (style === "salon") {
    var zf = Math.min(avant - 0.75, zMeubles + 0.45);
    poser(tapis(Math.min(2.6, L - 0.8), Math.min(1.7, avant - zMeubles + 0.1), 0xE4D9C4, 0x9C7B55), cx, (zMeubles + avant) / 2 - 0.02, 0);
    poser(fauteuil(BLEU), cx - 0.72, zf, 20); poser(fauteuil(BLEU), cx + 0.72, zf, -20);
    poser(tableRonde(0.3, 0.45, CHENE, NOIR), cx, Math.min(avant - 0.35, zf + 0.6), 0);
    /* une méridienne le long d'un côté, si le mur est libre à hauteur d'assise */
    var sg = morceau("g", zMeubles - 0.3, avant, 0.6), sd = morceau("d", zMeubles - 0.3, avant, 0.6), cote = sg[1] - sg[0] >= sd[1] - sd[0] ? sg : sd, lm = Math.min(1.5, cote[1] - cote[0] - 0.08);
    if (lm > 0.9) { var mr = fauteuil(0x8E9B7E, lm); coussins(mr, lm, 0xC9A646); poser(mr, cote === sg ? Z.x0 + 0.42 : Z.x1 - 0.42, cote[1] - 0.04 - lm / 2, cote === sg ? 90 : -90); }
    poser(lampadaire(), cx + 1.35, zf - 0.25, 0);
    poser(plante(1.3), Z.x1 - 0.28, avant - 0.28, 0);
    /* une étagère basse contre la maison, sur le plus long morceau libre */
    var me = morceau("m", Z.x0 + 0.05, Z.x1 - 0.05, 0.7);
    if (me[1] - me[0] > 0.8) poser(etagere(Math.min(1.4, me[1] - me[0] - 0.1), 0.62, 0.3), (me[0] + me[1]) / 2, fond + 0.17, 0);
  } else if (style === "repas") {
    var tl = Math.min(1.4, L - 1.6), tz = Math.min(avant - 0.85, Math.max(zMeubles + 0.55, (fond + avant) / 2 + 0.3));
    if (tl >= 0.8) {
      poser(tableRect(tl, 0.85, CHENE), cx, tz, 0);
      for (var i = 0; i < 2; i++) { var xc = cx + (i ? 1 : -1) * tl / 4; poser(chaise(NOIR, CHENE), xc, tz - 0.62, 0); poser(chaise(NOIR, CHENE), xc, tz + 0.62, 180); }
      poser(chaise(NOIR, CHENE), cx - tl / 2 - 0.4, tz, 90); poser(chaise(NOIR, CHENE), cx + tl / 2 + 0.4, tz, -90);
      suspension(tz, cx);
    }
    var mb = morceau("m", Z.x0 + 0.05, Z.x1 - 0.05, 0.85);
    if (mb[1] - mb[0] > 0.8) { var lb = Math.min(1.6, mb[1] - mb[0] - 0.1); poser(buffet(lb, 0.8), (mb[0] + mb[1]) / 2, fond + 0.22, 0); poser(plante(0.45, BLANC), (mb[0] + mb[1]) / 2 + lb / 2 - 0.2, fond + 0.22, 0).position.y = y0 + 0.825; }
    poser(plante(1.3), Z.x0 + 0.3, avant - 0.3, 0); poser(plante(1.0, BLANC), Z.x1 - 0.3, avant - 0.3, 0);
  } else if (style === "mixte" && L >= 3.6) {
    /* un peu des trois : coin repas à gauche, coin salon à droite, des plantes partout (devant la baie, sur les meubles) */
    var zr = Math.min(avant - 0.85, Math.max(zMeubles + 0.55, (fond + avant) / 2 + 0.3)), xr = Z.x0 + 0.95;
    poser(tableRonde(0.45, 0.75, CHENE, NOIR), xr, zr, 0);
    poser(chaise(NOIR, CHENE), xr, zr - 0.64, 0); poser(chaise(NOIR, CHENE), xr, zr + 0.64, 180);
    poser(chaise(NOIR, CHENE), xr - 0.64, zr, 90); poser(chaise(NOIR, CHENE), xr + 0.64, zr, -90);
    suspension(zr, xr);
    var xs = Z.x1 - 1.45, zs = Math.min(avant - 0.75, zMeubles + 0.45);
    poser(tapis(Math.min(2.3, Z.x1 - xs + 0.95), Math.min(1.5, avant - zMeubles + 0.05), 0xD8CDB4, 0x7E8C5E), xs + 0.1, (zMeubles + avant) / 2 - 0.02, 0);
    /* les fauteuils regardent la baie, un peu tournés l'un vers l'autre */
    poser(fauteuil(BLEU), xs - 0.6, zs, 20); poser(fauteuil(BLEU), xs + 0.6, zs, -20);
    poser(tableRonde(0.24, 0.48, ROTIN, ROTIN), xs, Math.min(avant - 0.3, zs + 0.64), 0);
    poser(lampadaire(), Z.x1 - 0.3, zs - 0.45, 0);
    poser(plante(1.2, BLANC), Z.x1 - 0.28, avant - 0.28, 0);
    var trou = (xs - 0.6 - 0.45) - (xr + 0.64 + 0.24);
    if (trou > 0.75) poser(jardiniere(Math.min(1.2, trou - 0.15)), (xr + 0.88 + xs - 1.05) / 2, avant - 0.2, 0);
    else if (trou > 0.3) poser(plante(1.1), (xr + 0.88 + xs - 1.05) / 2, avant - 0.3, 0);
    /* contre la maison : le buffet du côté de la table, l'étagère basse de l'autre */
    var mi = (Z.x0 + Z.x1) / 2, mb2 = morceau("m", Z.x0 + 0.05, mi + 0.6, 0.85);
    if (mb2[1] - mb2[0] > 0.8) { var lb2 = Math.min(1.4, mb2[1] - mb2[0] - 0.1); poser(buffet(lb2, 0.8), (mb2[0] + mb2[1]) / 2, fond + 0.22, 0); poser(plante(0.45, BLANC), (mb2[0] + mb2[1]) / 2 + lb2 / 2 - 0.2, fond + 0.22, 0).position.y = y0 + 0.825; }
    var me2 = morceau("m", Math.max(mi - 0.3, mb2[1] + 0.1), Z.x1 - 0.05, 0.65);
    if (me2[1] - me2[0] > 0.8) { var le2 = Math.min(1.3, me2[1] - me2[0] - 0.1); poser(etagere(le2, 0.62, 0.3), (me2[0] + me2[1]) / 2, fond + 0.17, 0); poser(plante(0.35, TERRE), (me2[0] + me2[1]) / 2 - le2 / 2 + 0.18, fond + 0.17, 0).position.y = y0 + 0.65; }
  } else if (style === "jardin" || style === "mixte") {
    poser(tapis(Math.min(2.0, L - 1.2), 1.2, 0xD8CDB4, 0x7E8C5E), cx + 0.3, avant - 0.75, 0);
    /* des plantes le long du devant, et une jardinière basse */
    poser(plante(1.5), Z.x0 + 0.3, avant - 0.3, 0); poser(plante(1.2, BLANC), Z.x1 - 0.3, avant - 0.3, 0);
    poser(jardiniere(Math.min(1.6, L * 0.35)), cx - L * 0.18, avant - 0.2, 0);
    poser(plante(0.7), Z.x1 - 0.75, avant - 0.25, 0);
    /* table bistrot et deux chaises */
    var xb = Z.x0 + 0.85, zb = Math.max(zMeubles + 0.3, avant - 1.0);
    poser(tableRonde(0.32, 0.74, 0xE9E4DA, NOIR), xb, zb, 0); poser(chaise(NOIR, NOIR), xb - 0.52, zb, 90); poser(chaise(NOIR, NOIR), xb + 0.52, zb, -90);
    /* fauteuil en rotin pour lire, avec sa lampe */
    var fr = fauteuil(ROTIN, 0.78); b(fr, 0.5, 0.1, 0.55, 0xF0EBE0, 0, 0.5, 0.06, 0.95); poser(fr, cx + 0.85, avant - 0.85, -20);
    poser(tableRonde(0.2, 0.5, ROTIN, ROTIN), cx + 0.25, avant - 0.6, 0); poser(lampadaire(), cx + 1.45, avant - 1.05, 0);
    /* étagère à plantes contre le côté libre */
    var ld = Math.min(1.0, avant - zMeubles);
    if (ld > 0.6 && libre("d", avant - ld - 0.35, avant - 0.35, 1.2)) { var et = etagere(ld, 1.1, 0.3); poser(et, Z.x1 - 0.17, avant - 0.35 - ld / 2, -90); poser(plante(0.35, BLANC), Z.x1 - 0.17, avant - 0.35 - ld / 2, 0).position.y = y0 + 1.13; }
    var mj = morceau("m", Z.x0 + 0.05, Z.x1 - 0.05, 0.5);
    if (mj[1] - mj[0] > 1.0) poser(banc(Math.min(1.2, mj[1] - mj[0] - 0.1), CHENE, 0x5E7A4A), (mj[0] + mj[1]) / 2, fond + 0.23, 0);
  }
  return G;
}
/* les ouvertures autour de la pièce, pour amenager() : les murs neufs (g, d, f) et le mur de la maison (m) */
function ouverturesPiece(d) {
  var o = { g: [], d: [], f: [], m: [] };
  (d.ouvertures || []).forEach(function (w) { if (o[w.mur]) o[w.mur].push({ a: w.pos, b: w.pos + w.l, bas: w.type === "fenetre" ? w.allege : 0 }); });
  var M = d.maison;
  if (M && M.visible !== false) (M.ouv || []).forEach(function (w) { if (w.allege < 2) o.m.push({ a: w.pos - M.dec, b: w.pos - M.dec + w.l, bas: w.type === "porte" ? 0 : w.allege }); });
  return o;
}

/* ---------- la maison ouverte (V40) : rez-de-chaussée, nouvelle pièce et étage soulevé, murs coupés à 1,10 m, avec les surfaces ----------
   d : maison {l, h, dec, p, ouv}, ep (murs de la maison), A, B, fermer, ouvertures (de la pièce), epP (murs neufs), etage (oui/non), niv (plancher de l'étage),
   es (escalier, dans le repère de la maison : u depuis son coin gauche, v depuis la façade vers le fond), pierre, menuiserie, textes {rez, etage, piece}. */
function etiquetteSurface(lignes, x, y, z, larg) {
  var W = 640, H = 64 + 70 * (lignes.length - 1), c = toile(W, H, function (t) {
    t.fillStyle = "rgba(21,49,92,0.93)"; t.beginPath();
    if (t.roundRect) t.roundRect(4, 4, W - 8, H - 8, 26); else t.rect(4, 4, W - 8, H - 8);
    t.fill(); t.strokeStyle = "#C9A646"; t.lineWidth = 5; t.stroke();
    t.textAlign = "center"; t.textBaseline = "middle";
    lignes.forEach(function (l, i) { t.fillStyle = i === 0 ? "#FFFFFF" : "#E9D79A"; t.font = i === 0 ? "700 40px Georgia, 'Noto Serif', serif" : "700 54px Georgia, 'Noto Serif', serif"; t.fillText(l, W / 2, 36 + i * 70); });
  });
  var tx = new CanvasTexture(c); tx.colorSpace = SRGBColorSpace;
  var sp = new Sprite(new SpriteMaterial({ map: tx, depthTest: false, depthWrite: false })); sp.position.set(x, y, z); sp.scale.set(larg, larg * H / W, 1); sp.renderOrder = 10;
  return sp;
}
function maisonOuverte(el, d, options) {
  options = options || {};
  var M = d.maison, ep = d.ep, P = M.p, A = d.A, B = d.B, epP = d.epP, niv = d.niv, es = d.es, COUPE = 1.1, ECART = d.etage ? 2.9 : 0, X0 = -M.dec;
  function hauteurPour(l) { if (options.hauteur) return options.hauteur; var pl = el.closest && el.closest(".plein"); return pl && el.clientHeight > 80 ? el.clientHeight : Math.round(l * 0.86); }
  var largeur = el.clientWidth || 340, hauteurV = hauteurPour(largeur);
  var rendu = new WebGLRenderer({ antialias: true, preserveDrawingBuffer: !!options.capture });
  rendu.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2)); rendu.setSize(largeur, hauteurV);
  rendu.toneMapping = ACESFilmicToneMapping; rendu.toneMappingExposure = 1.05; rendu.outputColorSpace = SRGBColorSpace;
  rendu.shadowMap.enabled = true; rendu.shadowMap.type = PCFShadowMap;
  el.innerHTML = ""; el.appendChild(rendu.domElement); rendu.domElement.style.display = "block"; rendu.domElement.style.width = "100%"; rendu.domElement.style.height = "auto";
  var scene = new Scene(); scene.background = new Color(0xF1EFE8);
  var mat = matieres(false);
  var mMaison = d.pierre ? mat.pierres : new MeshStandardMaterial({ color: 0xDAD4C8, roughness: 0.95 }), coupeM = new MeshStandardMaterial({ color: 0xB3A68E, roughness: 1 }), coupeN = new MeshStandardMaterial({ color: 0xCDD3D9, roughness: 0.8 });
  var carrelage = new MeshStandardMaterial({ color: 0xEDE6D8, roughness: 0.55 }), seuil = new MeshStandardMaterial({ color: 0xA9A39A, roughness: 0.9 });
  var mMen = d.menuiserie === "blanc" ? mat.pvcBlanc : mat.alu, fil = new MeshBasicMaterial({ color: 0x8A8F99 });
  var vitre = new MeshStandardMaterial({ color: 0x8DB8D6, roughness: 0.1, metalness: 0.1, transparent: true, opacity: 0.55, depthWrite: false });
  var herbe = new MeshStandardMaterial({ color: 0x86A862, roughness: 1 }), marche = new MeshStandardMaterial({ color: 0xA67C50, roughness: 0.7 });
  var rez = new Group(), haut = new Group(), fils = new Group(); scene.add(rez, haut, fils); haut.position.y = niv + ECART; haut.visible = !!d.etage;
  /* un mur droit le long de X (sens "x") ou de Z (sens "z"), coupé à 1,10 m ; ouvertures {a, l, bas, h, porte} */
  function mur(g, sens, u0, u1, c, epm, ouv, mt, mc) {
    function pose(a, b, ya, yb) {
      if (b - a < 0.005 || yb - ya < 0.005) return;
      var lx = sens === "x" ? b - a : epm, lz = sens === "x" ? epm : b - a, x = sens === "x" ? (a + b) / 2 : c, z = sens === "x" ? c : (a + b) / 2;
      g.add(boite(lx, yb - ya, lz, mt, x, (ya + yb) / 2, z));
      if (yb >= COUPE - 0.001) g.add(boite(lx + 0.002, 0.02, lz + 0.002, mc, x, yb + 0.01, z, false));
    }
    var o = (ouv || []).filter(function (w) { return w.a + w.l > u0 && w.a < u1; }).sort(function (p, q) { return p.a - q.a; }), u = u0;
    o.forEach(function (w) {
      var a = Math.max(u, w.a), b = Math.min(u1, w.a + w.l), bas = Math.max(0, w.bas), haut2 = Math.min(w.bas + w.h, COUPE);
      if (b <= a) return;
      pose(u, a, 0, COUPE); pose(a, b, 0, Math.min(bas, COUPE)); if (w.bas + w.h < COUPE) pose(a, b, w.bas + w.h, COUPE);
      var x = sens === "x" ? (a + b) / 2 : c, z = sens === "x" ? c : (a + b) / 2;
      if (w.porte) g.add(boite(sens === "x" ? b - a : epm, 0.02, sens === "x" ? epm : b - a, seuil, x, 0.01, z, false));
      else if (haut2 > bas) {
        var v = boite(sens === "x" ? b - a : 0.02, haut2 - bas, sens === "x" ? 0.02 : b - a, vitre, x, (bas + haut2) / 2, z, false); v.renderOrder = 2; g.add(v);
        g.add(boite(sens === "x" ? b - a + 0.04 : epm + 0.03, 0.035, sens === "x" ? epm + 0.03 : b - a + 0.04, mMen, x, bas - 0.0175, z, false));
      }
      u = b;
    });
    pose(u, u1, 0, COUPE);
  }
  function ouvMaison(etage) {
    return (M.ouv || []).filter(function (o) { return etage ? o.allege >= niv - 0.3 : o.allege < niv - 0.3; })
      .map(function (o) { return { a: X0 + o.pos, l: o.l, bas: etage ? o.allege - niv : o.allege, h: o.h, porte: o.type === "porte" }; });
  }
  function mursMaison(g, etage) {
    mur(g, "x", X0, X0 + M.l, -ep / 2, ep, ouvMaison(etage), mMaison, coupeM);
    mur(g, "x", X0, X0 + M.l, -P + ep / 2, ep, [], mMaison, coupeM);
    mur(g, "z", -P + ep, -ep, X0 + ep / 2, ep, [], mMaison, coupeM);
    mur(g, "z", -P + ep, -ep, X0 + M.l - ep / 2, ep, [], mMaison, coupeM);
  }
  /* sol dehors */
  var sol = new Mesh(new PlaneGeometry(40, 40), herbe); sol.rotation.x = -Math.PI / 2; sol.position.set(X0 + M.l / 2, -0.03, (B - P) / 2); sol.receiveShadow = true; scene.add(sol);
  /* ---- rez-de-chaussée de la maison ---- */
  var li = M.l - 2 * ep, pi = P - 2 * ep;
  rez.add(boite(li, 0.04, pi, mat.parquet, X0 + M.l / 2, 0.02, -P / 2));
  mursMaison(rez, false);
  /* l'escalier : une marche pleine par hauteur, du pied à la dernière marche */
  if (es) {
    var xe = X0 + (es.u0 + es.u1) / 2;
    for (var k = 0; k < es.n - 1; k++) {
      var hk = (k + 1) * es.hr, va = es.avant ? es.v0 + k * es.g : es.v1 - (k + 1) * es.g;
      rez.add(boite(es.u1 - es.u0, hk, es.g + 0.005, marche, xe, hk / 2, -(va + es.g / 2)));
    }
  }
  /* ---- la nouvelle pièce, devant ---- */
  var eg = d.fermer.g ? epP : 0, ed = d.fermer.d ? epP : 0, ef = d.fermer.f ? epP : 0;
  rez.add(boite(A - eg - ed, 0.04, B - ef, carrelage, (eg + A - ed) / 2, 0.02, (B - ef) / 2));
  function ouvPiece(k) { return (d.ouvertures || []).filter(function (o) { return o.mur === k; }).map(function (o) { return { a: o.pos, l: o.l, bas: o.allege, h: o.h, porte: o.type !== "fenetre" && o.type !== "baie" ? true : false, baie: o.type === "baie" }; }); }
  if (d.amenagement && d.amenagement !== "non") rez.add(amenager(d.amenagement, { x0: eg, x1: A - ed, z0: 0, z1: B - ef }, ouverturesPiece(Object.assign({}, d, { maison: Object.assign({ visible: true }, M) })), 0.04, function () { return 2.4; }, true));
  ["g", "d", "f"].forEach(function (k) {
    var neuf = d.fermer[k], mt = neuf ? mat.dedans : mat.existant, mc = neuf ? coupeN : coupeM, o = neuf ? ouvPiece(k) : [];
    if (k === "f") mur(rez, "x", 0, A, B - epP / 2, epP, o, mt, mc);
    else mur(rez, "z", 0, B - ef, k === "g" ? epP / 2 : A - epP / 2, epP, o, mt, mc);
  });
  /* ---- l'étage ---- */
  if (d.etage) {
    var dalle = function (u0, u1, v0, v1) { if (u1 - u0 > 0.01 && v1 - v0 > 0.01) haut.add(boite(u1 - u0, 0.12, v1 - v0, mat.parquet, X0 + (u0 + u1) / 2, -0.06, -(v0 + v1) / 2)); };
    if (es) {
      dalle(ep, es.u0, ep, P - ep); dalle(es.u1, M.l - ep, ep, P - ep);
      dalle(es.u0, es.u1, ep, es.t0); dalle(es.u0, es.u1, es.t1, P - ep);
      /* garde-corps : le long du trou, et au bout où l'on n'arrive pas */
      var uc = es.u0 <= ep + 0.01 ? es.u1 : es.u0, vb = es.avant ? es.t0 : es.t1, nb = Math.max(2, Math.round((es.t1 - es.t0) / 0.11));
      for (var r = 0; r <= nb; r++) haut.add(boite(0.025, 0.9, 0.025, mat.fer, X0 + uc, 0.45, -(es.t0 + (es.t1 - es.t0) * r / nb)));
      haut.add(boite(0.05, 0.04, es.t1 - es.t0 + 0.03, mat.fer, X0 + uc, 0.92, -(es.t0 + es.t1) / 2));
      for (var q = 0; q <= 7; q++) haut.add(boite(0.025, 0.9, 0.025, mat.fer, X0 + es.u0 + (es.u1 - es.u0) * q / 7, 0.45, -vb));
      haut.add(boite(es.u1 - es.u0, 0.04, 0.05, mat.fer, X0 + (es.u0 + es.u1) / 2, 0.92, -vb));
    } else dalle(ep, M.l - ep, ep, P - ep);
    mursMaison(haut, true);
    /* fils entre les deux niveaux, aux coins de la maison */
    [[X0, 0], [X0 + M.l, 0], [X0, -P], [X0 + M.l, -P]].forEach(function (c) { fils.add(boite(0.02, ECART + niv - COUPE, 0.02, fil, c[0], COUPE + (ECART + niv - COUPE) / 2, c[1], false)); });
  }
  /* les surfaces */
  var T = d.textes || {};
  if (T.rez) rez.add(etiquetteSurface(["Rez-de-chaussée", T.rez], X0 + M.l / 2 + 0.5, 2.2, -P / 2 + 0.2, 2.9));
  var meuble = d.amenagement && d.amenagement !== "non";
  if (T.piece) rez.add(etiquetteSurface(["Nouvelle pièce", T.piece], A / 2, meuble ? 2.7 : 1.95, meuble ? 0.2 : (B - ef) / 2 + 0.2, 2.9));
  if (T.etage && d.etage) haut.add(etiquetteSurface(["Étage", T.etage], X0 + M.l / 2 + 0.5, 2.1, -P / 2 + 0.5, 2.8));
  /* lumière */
  scene.add(new HemisphereLight(0xffffff, 0xB0A890, 1.5));
  var soleil = new DirectionalLight(0xFFF4E6, 2.2), cx = (Math.min(X0, 0) + Math.max(X0 + M.l, A)) / 2, cz = (B - P) / 2;
  soleil.position.set(cx - 7, 15, cz + 10); soleil.target.position.set(cx, 0, cz); scene.add(soleil, soleil.target);
  soleil.castShadow = true; soleil.shadow.mapSize.set(2048, 2048); var sc = soleil.shadow.camera; sc.left = -13; sc.right = 13; sc.top = 13; sc.bottom = -13; sc.near = 1; sc.far = 50;
  soleil.shadow.bias = -0.0004; soleil.shadow.normalBias = 0.02;
  scene.add(new AmbientLight(0xffffff, 0.2));
  var cam = new PerspectiveCamera(40, largeur / hauteurV, 0.05, 200), ctrl = new OrbitControls(cam, rendu.domElement);
  ctrl.enableDamping = false; ctrl.enablePan = true; ctrl.screenSpacePanning = true; ctrl.minDistance = 3; ctrl.maxDistance = 45; ctrl.maxPolarAngle = Math.PI / 2 - 0.04;
  function afficher() { rendu.render(scene, cam); }
  ctrl.addEventListener("change", afficher);
  var xmin = Math.min(X0, 0), xmax = Math.max(X0 + M.l, A), vue = "tout";
  function regarder(v) {
    vue = v === "etage" && !d.etage ? "tout" : v;
    rez.visible = vue !== "etage"; haut.visible = !!d.etage && vue !== "rez"; fils.visible = vue === "tout";
    var tx = (xmin + xmax) / 2, ty, tz, r, f;
    if (vue === "etage") { tz = -P / 2; ty = niv + ECART + 0.4; r = Math.max(M.l, P) * 0.64; f = 50; }
    else if (vue === "rez") { tz = (B - P) / 2; ty = 0.5; r = Math.max(xmax - xmin, P + B) * 0.58; f = 50; }
    else { tz = (B - P) / 2 - 0.3; ty = (niv + ECART + COUPE) * 0.5; r = Math.max(xmax - xmin, P + B, niv + ECART + COUPE) * 0.72; f = 30; }
    var t = -30 * Math.PI / 180, fr = f * Math.PI / 180, D2 = r / Math.tan(cam.fov / 2 * Math.PI / 180) / Math.min(1, cam.aspect) * 1.05;
    ctrl.target.set(tx, ty, tz);
    cam.position.set(tx + Math.sin(t) * Math.cos(fr) * D2, ty + Math.sin(fr) * D2, tz + Math.cos(t) * Math.cos(fr) * D2);
    cam.lookAt(ctrl.target); ctrl.update(); afficher();
  }
  regarder(options.vue || "tout");
  /* en passant au plein écran (ou en revenant), on recadre la vue choisie */
  function taille() { var l = el.clientWidth || largeur, h = hauteurPour(l); rendu.setSize(l, h); cam.aspect = l / h; cam.updateProjectionMatrix(); regarder(vue); }
  return {
    regarder: regarder, afficher: afficher, taille: taille, canvas: rendu.domElement,
    detruire: function () {
      ctrl.dispose();
      scene.traverse(function (o) { if (o.geometry) o.geometry.dispose(); if (o.material) [].concat(o.material).forEach(function (m) { Object.keys(m).forEach(function (k) { if (m[k] && m[k].isTexture) m[k].dispose(); }); m.dispose(); }); });
      rendu.dispose(); if (rendu.forceContextLoss) rendu.forceContextLoss(); el.innerHTML = "";
    }
  };
}
/* ---------- V52 : l'armature « dessin en relief » pour le PDF du ferronnier ----------
   c = { e: [direction vers l'œil, repère three], gauche, droite, haut, bas (cadrage du dessin, en mètres sur l'écran), W, H, k }
   Rend une image PNG exactement calée sur le dessin SVG (mêmes axes : les repères et les cotes se posent dessus). */
function armatureImage(d, c) {
  var k = c.k || 2.5, W = Math.round(c.W * k), H = Math.round(c.H * k);
  var rendu = new WebGLRenderer({ antialias: true, preserveDrawingBuffer: true });
  rendu.setPixelRatio(1); rendu.setSize(W, H, false);
  rendu.toneMapping = ACESFilmicToneMapping; rendu.toneMappingExposure = 1.15; rendu.outputColorSpace = SRGBColorSpace;
  rendu.shadowMap.enabled = true; rendu.shadowMap.type = PCFSoftShadowMap;
  var scene = new Scene(); scene.background = new Color(0xffffff);
  var pm = new PMREMGenerator(rendu); scene.environment = pm.fromScene(new RoomEnvironment(), 0.04).texture; scene.environmentIntensity = 0.9;
  var MA = matieresAcier(), mats = {}, aretes = new LineBasicMaterial({ color: d.acier ? 0x1d2a38 : 0x4a3820 }), bois = null;
  var x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
  d.pieces.forEach(function (q) {
    q.v.forEach(function (p) { x0 = Math.min(x0, p[0]); x1 = Math.max(x1, p[0]); y0 = Math.min(y0, p[1]); y1 = Math.max(y1, p[1]); });
    var g, m;
    if (d.acier && PROFIL_ACIER[q.t]) { g = profilPiece(q); m = estTube(q.t) ? MA.peint : MA.galva; }
    else {
      g = profilPiece({ t: "bois", v: q.v });
      if (!bois) bois = toile(256, 256, function (x, w, h) { x.fillStyle = "#fff"; x.fillRect(0, 0, w, h); var r = hasard(3); for (var i = 0; i < 160; i++) { x.strokeStyle = "rgba(120,80,40," + (0.05 + r() * 0.12) + ")"; x.lineWidth = 0.6 + r() * 1.8; var yy = r() * h; x.beginPath(); x.moveTo(0, yy); x.lineTo(w, yy + (r() - 0.5) * 6); x.stroke(); } });
      var cle = q.couleur || "#D9B47A";
      if (!mats[cle]) { var tx = new CanvasTexture(bois); tx.wrapS = tx.wrapT = RepeatWrapping; tx.colorSpace = SRGBColorSpace; mats[cle] = new MeshStandardMaterial({ map: tx, color: new Color(cle).lerp(new Color(0xffffff), 0.25), roughness: 0.85, side: DoubleSide }); }
      uvMetres(g, 0.6); m = mats[cle];
    }
    var me = new Mesh(g, m); me.castShadow = me.receiveShadow = true; scene.add(me);
    scene.add(new LineSegments(new EdgesGeometry(g, 28), aretes));
  });
  scene.add(new HemisphereLight(0xEAF2FA, 0xB8AE98, 1.2));
  var cx = (x0 + x1) / 2, cz = (y0 + y1) / 2, lum = new DirectionalLight(0xFFF3E0, 1.6);
  lum.position.set(cx - 4, 9, cz + 9); lum.target.position.set(cx, 0, cz); scene.add(lum, lum.target);
  lum.castShadow = true; lum.shadow.mapSize.set(2048, 2048); var sc = lum.shadow.camera; sc.left = -7; sc.right = 7; sc.top = 7; sc.bottom = -7; sc.near = 1; sc.far = 30;
  lum.shadow.bias = -0.0003; lum.shadow.normalBias = 0.01; lum.shadow.radius = 3;
  var ombre = new Mesh(new PlaneGeometry(30, 30), new ShadowMaterial({ opacity: 0.13 })); ombre.rotation.x = -Math.PI / 2; ombre.position.set(cx, 0, cz); ombre.receiveShadow = true; scene.add(ombre);
  var cam = new OrthographicCamera(c.gauche, c.droite, c.haut, c.bas, 1, 120);
  cam.position.set(c.e[0] * 60, c.e[1] * 60, c.e[2] * 60); cam.up.set(0, 1, 0); cam.lookAt(0, 0, 0); cam.updateProjectionMatrix();
  rendu.render(scene, cam);
  var url = rendu.domElement.toDataURL("image/png");
  scene.traverse(function (o) { if (o.geometry) o.geometry.dispose(); });
  [MA.galva, MA.peint].concat(Object.keys(mats).map(function (k2) { return mats[k2]; })).forEach(function (m2) { if (m2.map) m2.map.dispose(); m2.dispose(); });
  pm.dispose(); rendu.dispose(); if (rendu.forceContextLoss) rendu.forceContextLoss();
  return url;
}
window.Piece3D = { monter: monter, maison: maisonOuverte, armature: armatureImage };
