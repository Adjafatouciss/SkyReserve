package com.example.reservation_billets1.Config;

import com.example.reservation_billets1.Modele.*;
import com.example.reservation_billets1.Repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Crée des données de démonstration au démarrage, pour que les visiteurs
 * du portfolio puissent tester l'application tout de suite :
 * compagnies, avions, aéroports, vols, un compte voyageur et un compte admin.
 *
 * Activé seulement si la variable d'environnement DEMO_DATA vaut true,
 * et seulement si la base ne contient encore aucun vol.
 */
@Component
@Order(2) // après MigrationMotsDePasse
public class DonneesDemo implements CommandLineRunner {

    public static final String EMAIL_VOYAGEUR = "demo@skyreserve.ca";
    public static final String EMAIL_ADMIN = "admin@skyreserve.ca";
    public static final String MOT_DE_PASSE_DEMO = "demo1234";

    /**
     * Vol de démonstration : départ dans « joursAvantDepart » jours,
     * arrivée le même jour ou le lendemain (« arriveeLendemain »).
     */
    private record VolDemo(String numero, int joursAvantDepart, String heureDepart,
                           boolean arriveeLendemain, String heureArrivee, double prix,
                           String compagnie, String avion, String depart, String arrivee) {}

    // compagnie = code compagnie, avion = immatriculation, départ/arrivée = code aéroport
    private static final List<VolDemo> VOLS_DEMO = List.of(
            new VolDemo("AC870", 14, "19:30", true, "08:35", 689.0, "AC", "C-GDEM", "YUL", "CDG"),
            new VolDemo("AF345", 16, "11:20", false, "13:10", 712.0, "AF", "F-GDEM", "CDG", "YUL"),
            new VolDemo("HC401", 21, "22:45", true, "08:05", 845.0, "HC", "6V-DEM", "YUL", "DSS"),
            new VolDemo("HC402", 30, "10:15", false, "15:40", 829.0, "HC", "6V-DEM", "DSS", "YUL"),
            new VolDemo("AC402", 7, "07:00", false, "08:20", 189.0, "AC", "C-GDEM", "YUL", "YYZ"),
            new VolDemo("AC405", 9, "18:00", false, "19:20", 175.0, "AC", "C-GDEM", "YYZ", "YUL"),
            new VolDemo("AF718", 25, "16:05", false, "21:30", 399.0, "AF", "F-GDEM", "CDG", "DSS"));

    /** Un vol de démo qui part dans moins de 2 jours est repoussé dans le futur. */
    private static final int JOURS_MINIMUM_AVANT_DEPART = 2;

    private final boolean active;
    private final CompagnieAerienneRepository compagnies;
    private final AvionRepository avions;
    private final AeroportRepository aeroports;
    private final VolRepository vols;
    private final UtilisateurRepository utilisateurs;
    private final AdminRepository admins;
    private final PasswordEncoder passwordEncoder;

    public DonneesDemo(@Value("${app.demo-data:false}") boolean active,
                       CompagnieAerienneRepository compagnies,
                       AvionRepository avions,
                       AeroportRepository aeroports,
                       VolRepository vols,
                       UtilisateurRepository utilisateurs,
                       AdminRepository admins,
                       PasswordEncoder passwordEncoder) {
        this.active = active;
        this.compagnies = compagnies;
        this.avions = avions;
        this.aeroports = aeroports;
        this.vols = vols;
        this.utilisateurs = utilisateurs;
        this.admins = admins;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (!active) {
            return;
        }

        creerComptesDemo();

        // Compagnies, avions et aéroports : créés seulement s'ils manquent
        CompagnieAerienne airCanada = compagnie("Air Canada", "Canada", "AC");
        CompagnieAerienne airFrance = compagnie("Air France", "France", "AF");
        CompagnieAerienne airSenegal = compagnie("Air Sénégal", "Sénégal", "HC");

        avion("Airbus A330", 297, "C-GDEM", airCanada);
        avion("Boeing 777", 380, "F-GDEM", airFrance);
        avion("Airbus A321neo", 190, "6V-DEM", airSenegal);

        aeroport("Montréal-Trudeau", "Montréal", "Canada", "YUL");
        aeroport("Paris-Charles-de-Gaulle", "Paris", "France", "CDG");
        aeroport("Blaise-Diagne", "Dakar", "Sénégal", "DSS");
        aeroport("Toronto-Pearson", "Toronto", "Canada", "YYZ");

        // Vols de démo : chaque vol manquant est recréé, puis les dates sont mises à jour
        for (VolDemo demo : VOLS_DEMO) {
            boolean existe = vols.findAll().stream().anyMatch(v -> demo.numero().equals(v.getNumeroVol()));
            if (!existe) {
                creerVol(demo);
            }
        }
        rafraichirDatesVolsDemo();
    }

    /**
     * Chaque nuit à 4 h (et au démarrage) : les vols de démonstration déjà passés,
     * ou qui partent bientôt, sont repoussés dans le futur. Ainsi, un visiteur
     * trouve toujours des vols à réserver, même si l'application reste allumée longtemps.
     */
    @Scheduled(cron = "0 0 4 * * *", zone = "America/Toronto")
    public void rafraichirDatesVolsDemo() {
        if (!active) {
            return;
        }
        LocalDate limite = LocalDate.now().plusDays(JOURS_MINIMUM_AVANT_DEPART);

        for (Vol vol : vols.findAll()) {
            VolDemo demo = VOLS_DEMO.stream()
                    .filter(d -> d.numero().equals(vol.getNumeroVol()))
                    .findFirst().orElse(null);
            if (demo == null) {
                continue; // vol ajouté par un admin : on n'y touche pas
            }
            LocalDate depart;
            try {
                depart = LocalDate.parse(vol.getDateDepart());
            } catch (Exception e) {
                depart = LocalDate.MIN; // date illisible : on la remplace
            }
            if (depart.isBefore(limite)) {
                appliquerDates(vol, demo);
                vols.save(vol);
            }
        }
    }


    /** Dates du vol calculées à partir d'aujourd'hui. */
    private void appliquerDates(Vol v, VolDemo demo) {
        LocalDate depart = LocalDate.now().plusDays(demo.joursAvantDepart());
        LocalDate arrivee = demo.arriveeLendemain() ? depart.plusDays(1) : depart;
        v.setDateDepart(depart.toString());
        v.setHeureDepart(demo.heureDepart());
        v.setDateArrivee(arrivee.toString());
        v.setHeureArrivee(demo.heureArrivee());
    }

    private void creerComptesDemo() {
        boolean voyageurExiste = utilisateurs.findAll().stream()
                .anyMatch(u -> EMAIL_VOYAGEUR.equalsIgnoreCase(u.getEmail()));
        if (!voyageurExiste) {
            Utilisateur u = new Utilisateur();
            u.setNom("Demo");
            u.setPrenom("Visiteur");
            u.setEmail(EMAIL_VOYAGEUR);
            u.setMotDePasse(passwordEncoder.encode(MOT_DE_PASSE_DEMO));
            u.setTelephone("514-555-0100");
            utilisateurs.save(u);
        }

        if (admins.findByEmail(EMAIL_ADMIN) == null) {
            Admin a = new Admin();
            a.setNom("Demo");
            a.setPrenom("Admin");
            a.setEmail(EMAIL_ADMIN);
            a.setMotDePasse(passwordEncoder.encode(MOT_DE_PASSE_DEMO));
            admins.save(a);
        }
    }

    private CompagnieAerienne compagnie(String nom, String pays, String code) {
        CompagnieAerienne existante = trouverCompagnie(code);
        if (existante != null) {
            return existante;
        }
        CompagnieAerienne c = new CompagnieAerienne();
        c.setNomCompagnie(nom);
        c.setPays(pays);
        c.setCodeCompagnie(code);
        return compagnies.save(c);
    }

    private Avion avion(String modele, int capacite, String immatriculation, CompagnieAerienne compagnie) {
        Avion existant = trouverAvion(immatriculation);
        if (existant != null) {
            return existant;
        }
        Avion a = new Avion();
        a.setModele(modele);
        a.setCapacite(capacite);
        a.setImmatriculation(immatriculation);
        a.setCompagnieAerienne(compagnie);
        return avions.save(a);
    }

    private Aeroport aeroport(String nom, String ville, String pays, String code) {
        Aeroport existant = trouverAeroport(code);
        if (existant != null) {
            return existant;
        }
        Aeroport a = new Aeroport();
        a.setNomAeroport(nom);
        a.setVille(ville);
        a.setPays(pays);
        a.setCodeAeroport(code);
        return aeroports.save(a);
    }

    private void creerVol(VolDemo demo) {
        Vol v = new Vol();
        v.setNumeroVol(demo.numero());
        appliquerDates(v, demo);
        v.setPrix(demo.prix());
        v.setCompagnieAerienne(trouverCompagnie(demo.compagnie()));
        v.setAvion(trouverAvion(demo.avion()));
        v.setAeroportDepart(trouverAeroport(demo.depart()));
        v.setAeroportArrivee(trouverAeroport(demo.arrivee()));
        vols.save(v);
    }

    private CompagnieAerienne trouverCompagnie(String code) {
        return compagnies.findAll().stream()
                .filter(c -> code.equals(c.getCodeCompagnie())).findFirst().orElse(null);
    }

    private Avion trouverAvion(String immatriculation) {
        return avions.findAll().stream()
                .filter(a -> immatriculation.equals(a.getImmatriculation())).findFirst().orElse(null);
    }

    private Aeroport trouverAeroport(String code) {
        return aeroports.findAll().stream()
                .filter(a -> code.equals(a.getCodeAeroport())).findFirst().orElse(null);
    }
}
