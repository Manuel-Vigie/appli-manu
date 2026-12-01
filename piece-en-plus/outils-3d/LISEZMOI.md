# Vue 3D de « Ma pièce en plus »

`vue3d.js` est la source lisible de `../piece-3d.js` (la 3D réaliste : façade finie, structure, dedans).
`piece-3d.js` = ce fichier + three.js, assemblés en un seul fichier qui marche sans réseau.

Pour reconstruire après une modification de `vue3d.js` :

```
npm i three@0.187.0 esbuild@0.25
npx esbuild vue3d.js --bundle --format=iife --minify --legal-comments=none --outfile=piece-3d.js
```

puis remettre en tête de `piece-3d.js` le commentaire de licence MIT de three.js (voir l'en-tête actuel)
et copier le fichier à côté de `piece-en-plus.html`.

Puis mettre à jour `VERSION_3D` dans `piece-en-plus.html` avec l'empreinte du nouveau fichier :
`sha1sum piece-3d.js | cut -c1-8`. Sans cela, un téléphone peut garder l'ancienne 3D quelques minutes.
