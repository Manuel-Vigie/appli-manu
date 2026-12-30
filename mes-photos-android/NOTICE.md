# Mentions de licence

La recherche des photos intimes utilise deux modèles qui tournent **sur le téléphone** (aucune photo n'est envoyée nulle part) :
- **nsfwjs / Inception v3** (`app/src/main/assets/intimes/nsfw_inception.onnx`, converti en ONNX depuis le paquet npm nsfwjs 4.3.0), de Infinite Red et Gant Laborde, licence MIT (`licenses/nsfwjs-LICENSE-MIT.txt`) ;
- **open_nsfw** (`app/src/main/assets/intimes/nsfw_yahoo.onnx`, poids réduits à 8 bits), de Yahoo (licence BSD 2 clauses), version ONNX de opennsfw-standalone 0.0.6, Sector Labs, licence MIT (`licenses/opennsfw-standalone-LICENSE-MIT.txt`).
Jusqu'à la V103, l'appli utilisait NudeNet 320n (AGPL-3.0, `licenses/NudeNet-LICENSE-AGPL-3.0.txt`).

La recherche des animaux utilise deux modèles, sur le téléphone également, tous deux sous licence Apache-2.0 (même texte que `licenses/SFace-OpenCVZoo-LICENSE-Apache-2.0.txt`) :
- **EfficientNet-Lite2** (`app/src/main/assets/animaux/animaux_races.onnx`), de Google, poids du paquet efficientnet-lite2-pytorch-model, convertis en ONNX 8 bits ;
- **YOLOX-S** (`app/src/main/assets/animaux/animaux_cadres.onnx`), de Megvii, version ONNX de Kazuhito Takahashi (YOLOX-ONNX-TFLite-Sample), poids réduits à 8 bits.
Le test automatique utilise la photo libre « Chelsea » de scikit-image (CC0).

Moteur d'exécution du modèle : ONNX Runtime (Microsoft), licence MIT.

La recherche par visage utilise deux modèles de l'OpenCV Zoo (https://github.com/opencv/opencv_zoo), qui tournent aussi **sur le téléphone** :
- **YuNet** (détection des visages, `app/src/main/assets/faces/yunet.onnx`), de Shiqi Yu, licence MIT (`licenses/YuNet-LICENSE-MIT.txt`) ;
- **SFace** (reconnaissance, `app/src/main/assets/faces/sface.onnx`, version 2021dec), de Zhong et al., licence Apache-2.0 (`licenses/SFace-OpenCVZoo-LICENSE-Apache-2.0.txt`).
Les empreintes de visages sont gardées seulement dans la mémoire privée de l'appli (fichier `visages.tsv`), jamais envoyées.

**V95 (visages)** : détection des visages par Google ML Kit (`face-detection`, modèle fourni avec l'appli, sur le téléphone) ; reconnaissance par **SFace** (OpenCV Zoo, `app/src/main/assets/faces/sface.onnx`, licence Apache-2.0, voir `licenses/`) avec ONNX Runtime (MIT). Les empreintes restent dans `visages.tsv`, mémoire privée de l'appli.
