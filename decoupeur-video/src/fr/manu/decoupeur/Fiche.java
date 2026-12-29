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
            {"histoire", "L'histoire, dans l'ordre (facultatif)", "Exemple : le village, le pont, la montée, le retour", "3"},
            {"fort", "Moments à garder absolument (facultatif)", "Exemple : quand on fait signe au drone", "2"},
            {"eviter", "Ce qu'il ne faut pas montrer (facultatif)", "Exemple : le parking, les plaques des voitures", "2"},
            {"titre", "Titre du film (facultatif)", "Si c'est vide, ce sera le lieu", "1"},
            {"fin", "Petit mot de la fin (facultatif)", "Exemple : à l'année prochaine !", "1"},
    };
    /** Même forme que CHAMPS : ce que la voix doit raconter. */
    static final String[] VOIX = {"voix", "Ce que la voix doit raconter (facultatif)", "Exemple : parler du vieux moulin, de notre premier Noël ici", "2"};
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
        String a = clair(j.first()), b = clair(j.last());
        return a.equals(b) ? a : "du " + a + " au " + b;
    }

    private static String clair(String s) {
        int d = Integer.parseInt(s.substring(6));
        return (d == 1 ? "1er" : String.valueOf(d)) + " " + MOIS[Integer.parseInt(s.substring(4, 6)) - 1] + " " + s.substring(0, 4);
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
        ligne(b, "L'histoire, dans l'ordre", f.get("histoire"));
        ligne(b, "À garder absolument", f.get("fort"));
        ligne(b, "À ne pas montrer", f.get("eviter"));
        ligne(b, "Titre", f.get("titre"));
        ligne(b, "Petit mot de la fin", f.get("fin"));
        ligne(b, "Format", format == 1 ? "vertical 9:16, avec un cadre qui suit les personnes" : "horizontal 16:9");
        ligne(b, "Durée", new String[]{"environ 1 minute", "entre 2 et 3 minutes", "la plus longue possible, en gardant seulement les beaux passages"}[duree]);
        ligne(b, "Musique", new String[]{"douce et émouvante", "joyeuse et légère", "épique, qui monte en puissance"}[musique] + ", instrumentale, composée pour le film");
        ligne(b, "Son d'origine", son == 0 ? "à enlever" : "à garder doucement sous la musique");
    }

    /** La méthode pour écrire le texte lu par la voix. */
    private static void narration(StringBuilder b, String idees, boolean animaux) {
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
         .append("4. Chaque phrase doit correspondre à ce qu'on voit au même moment : si la voix parle d'une montagne, on doit la voir. Ne parle pas de ce qu'on ne voit dans aucune image").append(animaux ? ", sauf des animaux qui vivent là : leur photo sera ajoutée au film.\n" : ".\n")
         .append("5. La voix occupe environ les deux tiers du film. Pas de long silence au milieu d'un passage. Compte à peu près 1 000 caractères pour une minute de voix. Écris les nombres en lettres.\n")
         .append("6. Envoie-moi le texte prêt à copier dans un bloc, sans titre, sans note et sans minutage. S'il dépasse 4 000 caractères, coupe-le en plusieurs blocs numérotés.\n")
         .append("7. J'en ferai un audio avec Cartesia (voix Mathis, vitesse 0,9) et je te l'enverrai dans cette conversation. Prépare les images en attendant, et ne termine pas le film sans la voix.\n")
         .append("8. Quand la voix est posée, vérifie le film phrase par phrase et corrige tout ce qui ne correspond pas à l'image.\n");
        ligne(b, "Ce que la voix doit raconter", idees);
    }

    /** La demande de texte seule, à coller dans une conversation déjà commencée ou à envoyer dans une nouvelle. */
    static String messageTexte(Map<String, String> f, int format, int duree, int musique, int son, boolean animaux) {
        StringBuilder b = new StringBuilder("Fais des recherches, puis écris le texte de mon film. Je le transformerai en audio.\n\n");
        fiche(b, f, format, duree, musique, son);
        narration(b, f.get("voix"), animaux);
        b.append("\nSi mes vidéos sont déjà dans cette conversation, regarde-les avant d'écrire. Si elles n'y sont pas, fais les recherches et écris d'après la fiche, puis dis-moi ce qu'il faudra vérifier quand tu verras les images.");
        return b.toString();
    }

    static String message(Map<String, String> f, int format, int duree, int musique, int son, boolean voix, boolean animaux, int nbVideos, int nbZip, int nbPhotos, int nbZipPhotos) {
        StringBuilder b = new StringBuilder();
        String quoi = nbVideos > 1 ? "ces " + nbVideos + " vidéos" : nbVideos == 1 ? "cette vidéo" : "";
        if (nbPhotos > 0) quoi += (quoi.isEmpty() ? "" : " et ") + (nbPhotos > 1 ? "ces " + nbPhotos + " photos" : "cette photo");
        b.append("Fais un montage professionnel, comme un vrai film, avec ").append(quoi).append(".\n\n");
        fiche(b, f, format, duree, musique, son);
        b.append("\nLE STYLE\n")
         .append("- Intro de cinéma : les prénoms suivis de « présentent » sur fond noir, puis le titre, l'activité et la date sur une belle image large.\n")
         .append("- S'il y a une vidéo de carte ou de parcours, mets-la juste après le titre.\n")
         .append("- Un moment qui présente les participants avec leurs prénoms, puis de petits titres pour chaque partie de l'histoire.\n")
         .append("- Des fondus d'environ une seconde, calés sur la musique, et quelques petits zooms doux.\n")
         .append(nbPhotos > 0 ? "- Les photos : garde les plus belles et place-les au bon moment de l'histoire, d'après leur date et leur heure. Chacune reste environ 5 secondes, avec un zoom lent. Montre-les en entier, sans couper les visages.\n" : "")
         .append("- Lumière et couleurs harmonisées entre toutes les images, avec des blancs naturels.\n")
         .append("- Pour finir, une belle dernière image, « Fin », puis un générique court qui défile, avec une seule partie, « Dans leur propre rôle » : actrice principale, acteur principal, et un clin d'œil tiré du film (par exemple « Avec la participation du bonhomme de neige » ou « Dans le rôle de l'absente, la cabane »).\n")
         .append("- Pas de lignes réalisation, production, direction d'acteurs ou images : nos prénoms reviendraient trop souvent. Ils apparaissent une fois au début, une fois dans la présentation et une fois à la fin. Tout en bas, en petit, seulement les mentions obligatoires (instruments, carte).\n")
         .append("- La meilleure qualité possible sans agrandir l'image, en 1080p au maximum, dans un fichier .mp4 de moins de 400 Mo.\n")
         .append("- N'annonce que ce qui est filmé : pas de titre sur un moment qu'on ne voit pas.\n")
         .append("- N'invente ni nom, ni lieu, ni date. S'il manque une information, fais au mieux et dis-le-moi à la fin.\n");
        if (voix) narration(b, f.get("voix"), animaux);
        if (voix && animaux) b.append("\nLES ANIMAUX\n")
         .append("- Chaque fois que la voix parle d'un animal, cherche sur Internet une belle photo libre de droits de cet animal et montre-la à ce moment-là, pendant 3 à 4 secondes. N'en oublie aucun : relis tout le texte. Si une phrase en cite plusieurs, montre-les côte à côte, chacun quand son nom est dit.\n")
         .append("- Choisis-la dans la saison du film : dans la neige pour un film d'hiver, dans l'herbe et les fleurs au printemps ou en été, dans les couleurs d'automne en automne. Prends l'espèce qui vit vraiment à cet endroit.\n")
         .append("- Fais-la sortir doucement du paysage : bords fondus dans l'image filmée, couleurs accordées au film, zoom lent, et un petit effet de saison par-dessus (flocons, feuilles qui tombent, lumière du soleil). Un oiseau en vol peut traverser le ciel du film.\n")
         .append("- Pose ces photos par-dessus les images filmées, sans allonger le film, pour que la voix reste calée. Ensuite, revérifie toute la synchronisation : chaque phrase doit tomber sur la bonne image, avant, pendant et après chaque animal.\n")
         .append("- Dans le générique, ajoute les animaux à « Dans leur propre rôle », et cite l'auteur de chaque photo tout en bas, en petit.\n");
        b.append("\nLES FICHIERS\n");
        if (nbVideos > 0) b.append(nbVideos > 1 ? "Les vidéos sont coupées en " : "La vidéo est coupée en ").append(nbZip).append(nbZip > 1 ? " fichiers" : " fichier").append(" .zip, sans perte. Chaque .zip contient un morceau qui finit par .001, .002, etc. : recolle les morceaux dans l'ordre pour retrouver chaque vidéo. La taille totale est écrite dans le commentaire du .zip, pour vérifier.\n");
        if (nbPhotos > 0) b.append("Les photos sont entières, en qualité d'origine, dans ").append(nbZipPhotos > 1 ? "les " + nbZipPhotos + " fichiers .zip dont le nom commence" : "le fichier .zip dont le nom commence").append(" par « Photos ».\n");
        b.append("S'il manque un fichier, dis-le-moi avant de commencer.");
        return b.toString();
    }
}
