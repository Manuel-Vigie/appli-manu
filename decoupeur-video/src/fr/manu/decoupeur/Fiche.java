package fr.manu.decoupeur;

import java.util.Collection;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** La fiche du film : les informations à donner à Claude pour le montage. */
final class Fiche {
    /** cle, nom affiché, exemple, nombre de lignes */
    static final String[][] CHAMPS = {
            {"lieu", "Lieu", "Exemple : Saint-Dalmas-le-Selvage", "1"},
            {"activite", "Activité ou occasion", "Exemple : sortie raquettes, anniversaire", "1"},
            {"date", "Date", "Exemple : 19 décembre 2026", "1"},
            {"noms", "Prénoms des participants", "Exemple : Léa et Paul", "1"},
            {"qui", "Comment les reconnaître (facultatif)", "Exemple : Paul a un bonnet bleu", "2"},
            {"filmeur", "Qui a filmé (facultatif)", "Exemple : Paul avec le drone, Léa avec son téléphone", "1"},
            {"histoire", "L'histoire, dans l'ordre (facultatif)", "Exemple : le village, le pont, la montée, le retour", "3"},
            {"fort", "Moments à garder absolument (facultatif)", "Exemple : quand on fait signe au drone", "2"},
            {"eviter", "Ce qu'il ne faut pas montrer (facultatif)", "Exemple : le parking, les plaques des voitures", "2"},
            {"titre", "Titre du film (facultatif)", "Si c'est vide, ce sera le lieu", "1"},
            {"fin", "Petit mot de la fin (facultatif)", "Exemple : à l'année prochaine !", "1"},
    };
    /** Même forme que CHAMPS : une envie pour l'intro. */
    static final String[] INTRO = {"intro", "Une idée pour l'intro (facultatif)", "Exemple : une étoile qui tombe, le soleil qui se lève", "1"};
    /** Même forme que CHAMPS : ce que la voix doit raconter. */
    static final String[] VOIX = {"voix", "Ce que la voix doit raconter (facultatif)", "Exemple : parler du vieux moulin, de notre premier Noël ici", "2"};
    /** Même forme que CHAMPS : le village visité ce jour-là. */
    static final String[][] VILLAGE = {
            {"village_nom", "Nom du village", "Exemple : Roubion", "1"},
            {"village_vu", "Ce que vous y avez vu ou fait (facultatif)", "Exemple : la vieille porte, l'église, un café sur la place", "2"},
    };
    static final String[] VILLAGE_QUAND = {"Avant la rando", "Après la rando"};
    static final String[] VILLAGE_DUREES = {"1 minute", "2 minutes", "3 min ou plus"};
    private static final String APPAREILS = "- S'il y a plusieurs appareils (drone, téléphones), mélange les points de vue : le drone pour les grands paysages, le téléphone pour les visages et les détails. Leurs horloges peuvent être décalées : compare les images pour remettre tout dans l'ordre.\n";
    static final String[] FORMATS = {"Horizontal", "Vertical"};
    static final String[] DUREES = {"1 minute", "2 à 3 min", "Longue"};
    static final String[] MUSIQUES = {"Douce", "Joyeuse", "Épique"};
    static final String[] SONS = {"L'enlever", "Le garder"};
    private static final String[] MOIS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre"};
    private static final Pattern JOUR = Pattern.compile("(?<![0-9])(20[0-9]{2})(0[1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])");

    /** Lit la date dans le nom des vidéos (DJI_20261219…). Renvoie "" si elle n'y est pas. */
    static String date(Collection<String> noms) {
        TreeSet<String> j = new TreeSet<String>();
        for (String n : noms) { Matcher m = JOUR.matcher(n); if (m.find()) j.add(m.group(1) + m.group(2) + m.group(3)); }
        if (j.isEmpty()) return "";
        String a = jour(j.first()), b = jour(j.last());
        return a.equals(b) ? a : "du " + a + " au " + b;
    }

    private static String jour(String s) {
        int d = Integer.parseInt(s.substring(6));
        return (d == 1 ? "1er" : String.valueOf(d)) + " " + MOIS[Integer.parseInt(s.substring(4, 6)) - 1] + " " + s.substring(0, 4);
    }

    private static final Pattern DRONE = Pattern.compile("^DJI_20[0-9]{6}([0-9]{2})([0-9]{2})[0-9]{2}_([0-9]+).*");
    private static final Pattern TELEPHONE = Pattern.compile("^[A-Za-z]*_?20[0-9]{6}_([0-9]{2})([0-9]{2})([0-9]{2}).*");

    /** Un nom lisible : « Vidéo 0104 · 12:06 » pour le drone, « Vidéo de 12:07:14 » pour le téléphone, sinon le nom du fichier. */
    static String clair(String nom) {
        Matcher m = DRONE.matcher(nom);
        if (m.matches()) return "Vidéo " + m.group(3) + " · " + m.group(1) + ":" + m.group(2);
        m = TELEPHONE.matcher(nom);
        return m.matches() ? "Vidéo de " + m.group(1) + ":" + m.group(2) + ":" + m.group(3) : nom;
    }

    static boolean dejaConvertie(String nom) { return nom.matches(".*_(horizontal|vertical)_(1080p|720p).*"); }

    private static void ligne(StringBuilder b, String nom, String v) {
        if (v != null && !v.trim().isEmpty()) b.append("- ").append(nom).append(" : ").append(v.trim()).append('\n');
    }

    private static void fiche(StringBuilder b, Map<String, String> f, int format, int duree, int musique, int son) {
        b.append("LA FICHE DU FILM\n");
        ligne(b, "Lieu", f.get("lieu"));
        ligne(b, "Activité", f.get("activite"));
        ligne(b, "Date", f.get("date"));
        ligne(b, "Participants", f.get("noms"));
        ligne(b, "Comment les reconnaître", f.get("qui"));
        ligne(b, "Qui a filmé", f.get("filmeur"));
        ligne(b, "L'histoire, dans l'ordre", f.get("histoire"));
        ligne(b, "À garder absolument", f.get("fort"));
        ligne(b, "À ne pas montrer", f.get("eviter"));
        ligne(b, "Titre", f.get("titre"));
        ligne(b, "Petit mot de la fin", f.get("fin"));
        if (village(f)) {
            ligne(b, "Village visité", (nomVillage(f).isEmpty() ? "nom à retrouver, voir LE VILLAGE" : nomVillage(f)) + (apres(f) ? ", après la randonnée" : ", avant la randonnée"));
            ligne(b, "Dans le village", f.get("village_vu"));
        }
        ligne(b, "Format", format == 1 ? "vertical 9:16, avec un cadre qui suit les personnes" : "horizontal 16:9");
        ligne(b, "Durée", new String[]{"environ 1 minute", "entre 2 et 3 minutes", "la plus longue possible, en gardant seulement les beaux passages"}[duree] + (village(f) ? ", sans compter la partie du village, qui s'ajoute" : ""));
        ligne(b, "Musique", new String[]{"douce et émouvante", "joyeuse et légère", "épique, qui monte en puissance"}[musique] + ", instrumentale, composée pour le film");
        ligne(b, "Son d'origine", son == 0 ? "à enlever" : "à garder doucement sous la musique");
    }

    static boolean village(Map<String, String> f) { return "oui".equals(f.get("village")); }

    private static String nomVillage(Map<String, String> f) { String n = f.get("village_nom"); return n == null ? "" : n.trim(); }

    private static boolean apres(Map<String, String> f) { return "1".equals(f.get("village_quand")); }

    /** La partie du film qui présente le village visité ce jour-là. */
    private static void partieVillage(StringBuilder b, Map<String, String> f, boolean voix) {
        String nom = nomVillage(f), d = f.get("village_duree"), quand = apres(f) ? "après" : "avant";
        b.append("\nLE VILLAGE\n")
         .append("- Nous avons visité ").append(nom.isEmpty() ? "un village" : "le village de " + nom).append(' ').append(quand).append(" la randonnée. Présente-le comme un petit reportage : c'est une vraie partie du film, placée ").append(quand).append(" la randonnée, avec son titre à l'écran.\n")
         .append("- Cette partie dure ").append("0".equals(d) ? "environ 1 minute" : "2".equals(d) ? "3 minutes ou plus, si les images le permettent" : "environ 2 minutes").append(", en plus du reste du film.\n");
        if (nom.isEmpty()) b.append("- Je n'ai pas écrit son nom : retrouve-le avec le panneau d'entrée, la position enregistrée dans les photos ou les monuments. Si tu n'es pas sûr, demande-moi.\n");
        b.append("- Repère les images du village d'après leur date, leur heure et ce qu'on y voit. Ne les mélange pas avec celles de la randonnée.\n")
         .append("- Raconte la visite dans l'ordre d'une promenade : d'abord où il se trouve (une petite carte animée si tu peux), une vue large, puis l'entrée, les ruelles, la place, l'église, la fontaine et les détails qui ont du charme.\n")
         .append("- Fais des recherches approfondies sur ce village, dans plusieurs sources sérieuses (commune, office de tourisme, patrimoine, parc naturel) : son altitude, le nombre et le nom de ses habitants, l'origine de son nom, son histoire, son église et ses monuments, les métiers et les traditions d'autrefois, les fêtes, les spécialités, une légende ou une anecdote. N'invente rien.\n")
         .append("- Ajoute de petits textes discrets à l'écran : le nom des endroits montrés, et deux ou trois chiffres (altitude, habitants, date de l'église).\n");
        if (voix) b.append("- La voix détaille le village : chaque phrase parle de l'endroit qu'on voit à ce moment-là. Donne quelques belles histoires plutôt qu'une longue liste de dates.\n");
        b.append("- Si je n'ai pas assez d'images, utilise d'abord mieux les miennes : zooms lents, détails, photos. Ensuite seulement, complète avec quelques photos libres de droits de ce village précis, dans la saison du film, jamais d'un autre village. Une carte postale ancienne libre de droits peut se fondre dans la vue d'aujourd'hui. Mes images restent les plus nombreuses.\n")
         .append(apres(f) ? "- Soigne le passage de la randonnée au village (la route, la fin du sentier ou un beau fondu), et garde la fin du film pour après.\n" : "- Soigne le passage du village à la randonnée (la route, le départ du sentier ou un beau fondu).\n")
         .append("- Dans le générique, ajoute ").append(nom.isEmpty() ? "le village" : "« le village de " + nom + " »").append(" à « Dans leur propre rôle », et cite en petit l'auteur de chaque photo qui ne vient pas de moi. À la fin, dis-moi lesquelles tu as ajoutées.\n");
    }

    /** La méthode pour écrire le texte lu par la voix. */
    private static void narration(StringBuilder b, String idees, boolean animaux, boolean village) {
        b.append("\nLE TEXTE ET LA VOIX\n")
         .append("Une voix raconte le film. Écris-moi son texte, dans cet ordre :\n")
         .append("1. Regarde d'abord toutes les images, du début à la fin, et note ce qu'on voit à chaque moment.\n")
         .append("2. Fais des recherches approfondies sur Internet, dans plusieurs sources sérieuses (office de tourisme, commune, parc naturel, guides de randonnée) :\n")
         .append("   - le lieu : où il se trouve, son altitude, son histoire, l'origine de son nom, les villages voisins, les anecdotes et les légendes ;\n")
         .append("   - la randonnée ou l'activité : le départ, l'itinéraire, la distance, le dénivelé, la durée, les étapes, les sommets et les vues ;\n")
         .append("   - la nature à cette saison : les animaux, les arbres, les fleurs, les roches ;\n")
         .append("   - tout ce qui peut rendre le film plus professionnel et plus intéressant.\n")
         .append("   Compare les sources entre elles. Si j'ai donné une carte ou une trace, ses chiffres passent avant ceux d'Internet. Si une information de la fiche te semble fausse, dis-le-moi. Donne-moi la liste de tes sources, en dehors du texte à copier.\n")
         .append("3. Écris un texte en français simple et chaleureux, un peu poétique, avec une touche d'humour, à la première personne (« nous »). N'invente aucun fait.\n")
         .append("4. Chaque phrase doit correspondre à ce qu'on voit au même moment : si la voix parle d'une montagne, on doit la voir. Ne parle pas de ce qu'on ne voit dans aucune image").append(animaux && village ? ", sauf des animaux qui vivent là et du village : leurs photos seront ajoutées au film.\n" : animaux ? ", sauf des animaux qui vivent là : leur photo sera ajoutée au film.\n" : village ? ", sauf du village si une photo ajoutée le montre.\n" : ".\n")
         .append("5. La voix occupe environ les deux tiers du film. Pas de long silence au milieu d'un passage. Compte à peu près 1 000 caractères pour une minute de voix. Écris les nombres en lettres.\n")
         .append("6. Envoie-moi le texte prêt à copier dans un bloc, sans titre, sans note et sans minutage. S'il dépasse 4 000 caractères, coupe-le en plusieurs blocs numérotés.\n")
         .append("7. J'en ferai un audio avec Cartesia (voix Mathis, vitesse 0,9) et je te l'enverrai dans cette conversation. Prépare les images en attendant, et ne termine pas le film sans la voix.\n")
         .append("8. Quand la voix est posée, vérifie le film phrase par phrase et corrige tout ce qui ne correspond pas à l'image.\n");
        ligne(b, "Ce que la voix doit raconter", idees);
    }

    static final int PLUS_TARD = 0, JOINTE = 1, DEJA = 2;

    /** La voix est déjà enregistrée : Claude ne doit pas écrire d'autre texte. « liste » : les fichiers audio, dans l'ordre. */
    static String voixPrete(String liste, int n, int ou) {
        return "\nLA VOIX DU FILM\n"
                + "- Elle est déjà enregistrée. " + (n > 1 ? "Ces " + n + " fichiers audio se suivent dans cet ordre : " : "Le fichier audio : ") + liste + ".\n"
                + (ou == JOINTE ? "- Elle est jointe à ce message.\n" : ou == DEJA ? "- Elle est déjà dans cette conversation.\n" : "- Elle arrivera avec mon dernier envoi. Prépare les images en attendant, et ne termine pas le film sans elle.\n")
                + "- N'écris pas d'autre texte et n'utilise aucun autre fichier audio.\n"
                + "- Écoute-la en entier, puis cale chaque phrase sur l'image dont elle parle. Vérifie ensuite le film phrase par phrase, et corrige tout ce qui ne correspond pas.\n"
                + "- Fais quand même des recherches pour les titres, les chiffres à l'écran et les photos à ajouter. Si une phrase te semble fausse, dis-le-moi.\n";
    }

    /** La demande de texte seule, à coller dans une conversation déjà commencée ou à envoyer dans une nouvelle. */
    static String messageTexte(Map<String, String> f, int format, int duree, int musique, int son, boolean animaux) {
        StringBuilder b = new StringBuilder("Fais des recherches, puis écris le texte de mon film. Je le transformerai en audio.\n\n");
        fiche(b, f, format, duree, musique, son);
        narration(b, f.get("voix"), animaux, village(f));
        if (village(f)) partieVillage(b, f, true);
        b.append("\nSi mes vidéos sont déjà dans cette conversation, regarde-les avant d'écrire. Si elles n'y sont pas, fais les recherches et écris d'après la fiche, puis dis-moi ce qu'il faudra vérifier quand tu verras les images.");
        return b.toString();
    }

    static String message(Map<String, String> f, int format, int duree, int musique, int son, boolean voix, boolean animaux, String audio, int nbVideos, int nbZip, int nbPhotos, int nbZipPhotos, String envoi) {
        StringBuilder b = new StringBuilder();
        String quoi = nbVideos > 1 ? "ces " + nbVideos + " vidéos" : nbVideos == 1 ? "cette vidéo" : "";
        if (nbPhotos > 0) quoi += (quoi.isEmpty() ? "" : " et ") + (nbPhotos > 1 ? "ces " + nbPhotos + " photos" : "cette photo");
        b.append("Fais un montage professionnel, comme un vrai film, avec ").append(quoi).append(".\n\n");
        fiche(b, f, format, duree, musique, son);
        b.append("\nLE STYLE\n")
         .append("- Une belle intro de cinéma, de 15 à 20 secondes, créée pour ce film et différente des autres. Pars d'une des plus belles images et fais-la vivre avec un effet de lumière lié à l'histoire ou au lieu : une étoile filante, le jour qui se lève, la brume qui s'ouvre, des flocons. D'abord les prénoms suivis de « présentent », puis le titre, l'activité et la date, qui apparaissent en douceur. La musique accompagne l'effet, et la voix commence seulement après.\n")
         .append(f.get("intro") == null || f.get("intro").trim().isEmpty() ? "" : "- Mon idée pour l'intro : " + f.get("intro").trim() + "\n")
         .append(village(f) && !apres(f) ? "- S'il y a une vidéo de carte ou de parcours, mets-la après le village, au départ de la randonnée.\n" : "- S'il y a une vidéo de carte ou de parcours, mets-la juste après le titre.\n")
         .append("- Un moment qui présente les participants avec leurs prénoms, puis de petits titres pour chaque partie de l'histoire.\n")
         .append("- Des fondus d'environ une seconde, calés sur la musique, et quelques petits zooms doux.\n")
         .append(nbPhotos > 0 ? "- Les photos : garde les plus belles et place-les au bon moment de l'histoire, d'après leur date et leur heure. Chacune reste environ 5 secondes, avec un zoom lent. Montre-les en entier, sans couper les visages.\n" : "")
         .append("- Lumière et couleurs harmonisées entre toutes les images, avec des blancs naturels.\n")
         .append(nbVideos + nbPhotos > 1 ? APPAREILS : "")
         .append("- Pour finir, une belle dernière image, « Fin », puis un générique court qui défile, avec une seule partie, « Dans leur propre rôle » : actrice principale, acteur principal, et un clin d'œil tiré du film (par exemple « Avec la participation du bonhomme de neige » ou « Dans le rôle de l'absente, la cabane »).\n")
         .append("- Pas de lignes réalisation, production, direction d'acteurs ou images : nos prénoms reviendraient trop souvent. Ils apparaissent une fois au début, une fois dans la présentation et une fois à la fin. Tout en bas, en petit, seulement les mentions obligatoires (instruments, carte).\n")
         .append("- La meilleure qualité possible sans agrandir l'image, en 1080p au maximum, dans un fichier .mp4 de moins de 400 Mo.\n")
         .append("- N'annonce que ce qui est filmé : pas de titre sur un moment qu'on ne voit pas.\n")
         .append("- N'invente ni nom, ni lieu, ni date. S'il manque une information, fais au mieux et dis-le-moi à la fin.\n")
         .append("- Si une explication, une carte, un texte à l'écran ou une image te semble utile pour mieux comprendre le film, ajoute-la sans me demander : je te fais confiance. Reste fidèle aux faits et aux informations que je donne, et dis-moi à la fin ce que tu as ajouté.\n");
        if (village(f)) partieVillage(b, f, voix);
        if (audio != null) b.append(audio);
        else if (voix) narration(b, f.get("voix"), animaux, village(f));
        if (voix && animaux) b.append("\nLES ANIMAUX\n")
         .append("- Chaque fois que la voix parle d'un animal, cherche sur Internet une belle photo libre de droits de cet animal et montre-la à ce moment-là, pendant 3 à 4 secondes. N'en oublie aucun : relis tout le texte. Si une phrase en cite plusieurs, montre-les côte à côte, chacun quand son nom est dit.\n")
         .append("- Choisis-la dans la saison du film : dans la neige pour un film d'hiver, dans l'herbe et les fleurs au printemps ou en été, dans les couleurs d'automne en automne. Prends l'espèce qui vit vraiment à cet endroit.\n")
         .append("- Fais-la sortir doucement du paysage : bords fondus dans l'image filmée, couleurs accordées au film, zoom lent, et un petit effet de saison par-dessus (flocons, feuilles qui tombent, lumière du soleil). Un oiseau en vol peut traverser le ciel du film.\n")
         .append("- Pose ces photos par-dessus les images filmées, sans allonger le film, pour que la voix reste calée. Ensuite, revérifie toute la synchronisation : chaque phrase doit tomber sur la bonne image, avant, pendant et après chaque animal.\n")
         .append("- Dans le générique, ajoute les animaux à « Dans leur propre rôle », et cite l'auteur de chaque photo tout en bas, en petit.\n");
        fichiers(b, nbVideos, nbZip, nbPhotos, nbZipPhotos);
        b.append("S'il manque un fichier, dis-le-moi avant de commencer.\n").append(envoi);
        return b.toString().trim();
    }

    /** Ce que représentent des fichiers .zip, d'après leurs noms. */
    static final class Compte {
        final int videos, zipVideos, photos, zipPhotos;
        Compte(Collection<String> noms) {
            TreeSet<String> v = new TreeSet<String>();
            TreeSet<Integer> lots = new TreeSet<Integer>();
            int zv = 0, ph = 0, zp = 0;
            for (String n : noms) {
                if (Photos.estPhotos(n)) { zp++; if (lots.add(Photos.lot(n))) ph += Photos.total(n); }
                else { zv++; v.add(n.replaceAll("_partie_[0-9]+_sur_[0-9]+.*", "")); }
            }
            videos = v.size(); zipVideos = zv; photos = ph; zipPhotos = zp;
        }
        @Override public String toString() { return (videos > 0 ? videos > 1 ? videos + " vidéos" : "1 vidéo" : "") + (videos > 0 && photos > 0 ? " et " : "") + (photos > 0 ? photos > 1 ? photos + " photos" : "1 photo" : ""); }
    }

    /** Ce que Claude doit faire de ce lot. « fin » : la personne n'a plus rien à envoyer ensuite. */
    static String envoi(int numero, int total, int nb, boolean fin) {
        if (total == 1 && fin) return "";
        StringBuilder b = new StringBuilder("\nENVOI EN PLUSIEURS FOIS\n").append("- Ceci est l'envoi ").append(numero).append(" sur ").append(total).append(" : ").append(nb).append(nb > 1 ? " fichiers .zip.\n" : " fichier .zip.\n");
        if (numero < total) b.append("- Ne commence pas encore. Vérifie seulement que ces fichiers sont arrivés entiers, et réponds-moi en une phrase que tu attends la suite.\n");
        else if (!fin) b.append("- D'autres images du même film arriveront plus tard, dans cette conversation. En attendant, vérifie les fichiers, regarde les images et commence les recherches. N'écris pas encore le texte définitif et ne fais pas le montage : attends que je te dise que tout est là.\n");
        else b.append("- C'est le dernier envoi : tu as maintenant tout. Tu peux commencer.\n");
        return b.toString();
    }

    /** Le message des envois suivants. « neuf » : les images que Claude ne connaît pas encore, ou null si ce lot était déjà annoncé. */
    static String messageSuite(Map<String, String> f, int format, int duree, int musique, int son, boolean voix, boolean animaux, String audio, Compte neuf, Compte tout, boolean fin, String envoi) {
        StringBuilder b = new StringBuilder(neuf == null ? "Voici la suite des fichiers de mon film." : "Voici de nouvelles images pour mon film : " + neuf + ". Elles vont dans le même film que celles déjà envoyées dans cette conversation.");
        b.append(" Si tu ne vois pas les envois d'avant, dis-le-moi tout de suite : je me suis peut-être trompé de conversation.\n");
        if (neuf != null) {
            b.append("\nLES NOUVELLES IMAGES\n")
             .append("- Regarde-les toutes, puis place chacune au bon moment de l'histoire, d'après la date, l'heure et ce qu'on y voit.\n")
             .append(APPAREILS)
             .append("- Quand deux appareils ont filmé le même moment, passe de l'un à l'autre, ou garde la plus belle prise. Accorde les couleurs et la lumière, et stabilise doucement les images qui bougent.\n")
             .append(format == 1 ? "- Si une image est horizontale, recadre-la en suivant les personnes, sans couper les visages.\n" : "- Si une image est verticale, garde-la entière sur un fond flou tiré de la même image, ou recadre-la sans couper les visages.\n")
             .append("- Garde tout ce qu'on a déjà décidé ensemble. Si un film est déjà monté, refais-le avec ces images, sans perdre ce qui me plaisait.\n");
            if (voix) b.append("- Si le texte est déjà écrit ou si l'audio est déjà fait, garde-les et cale les nouvelles images sur les bonnes phrases. Propose-moi une phrase nouvelle seulement si elle apporte vraiment quelque chose. Ensuite, revérifie la synchronisation du début à la fin.\n");
            b.append('\n');
            fiche(b, f, format, duree, musique, son);
            if (village(f)) partieVillage(b, f, voix);
            if (voix && animaux) b.append("\nN'oublie pas de montrer les animaux dont parle la voix, en photo, dans la saison du film.\n");
        }
        b.append(envoi);
        if (fin) {
            b.append("- En tout, tu dois avoir ").append(tout).append(" : ");
            if (tout.zipVideos > 0) b.append(tout.zipVideos).append(tout.zipVideos > 1 ? " fichiers .zip de vidéo" : " fichier .zip de vidéo");
            if (tout.zipPhotos > 0) b.append(tout.zipVideos > 0 ? " et " : "").append(tout.zipPhotos).append(tout.zipPhotos > 1 ? " fichiers .zip de photos" : " fichier .zip de photos");
            b.append(". S'il en manque un, dis-le-moi avant de commencer.\n")
             .append("- Recolle les morceaux .001, .002, etc., puis suis la demande de mon premier message").append(audio != null ? ", avec la voix décrite ci-dessous.\n" : voix ? " : d'abord le texte de la voix s'il n'est pas encore écrit, puis le film.\n" : ".\n");
            if (audio != null) b.append(audio);
        }
        return b.toString().trim();
    }

    private static void fichiers(StringBuilder b, int nbVideos, int nbZip, int nbPhotos, int nbZipPhotos) {
        b.append("\nLES FICHIERS\n");
        if (nbVideos > 0) b.append(nbVideos > 1 ? "Les vidéos sont coupées en " : "La vidéo est coupée en ").append(nbZip).append(nbZip > 1 ? " fichiers" : " fichier").append(" .zip, sans perte. Chaque .zip contient un morceau qui finit par .001, .002, etc. : recolle les morceaux dans l'ordre pour retrouver chaque vidéo. La taille totale est écrite dans le commentaire du .zip, pour vérifier.\n");
        if (nbPhotos > 0) b.append("Les photos sont entières, en qualité d'origine, dans ").append(nbZipPhotos > 1 ? "les " + nbZipPhotos + " fichiers .zip dont le nom commence" : "le fichier .zip dont le nom commence").append(" par « Photos ».\n");
    }
}
