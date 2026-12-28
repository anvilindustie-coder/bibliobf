package com.example.data.model

import java.text.Normalizer

/**
 * Répertoire complet, dédupliqué et intelligent des villes et établissements scolaires du Burkina Faso.
 * Reconnaît les sigles officiels (PMK, LPZK, LTN-ASL, LPRK, LSRK, LOC, CNDK, etc.),
 * gère les abréviations courantes ("st" -> "saint", sans accents), filtre strictement par ville,
 * et fusionne automatiquement les nouveaux établissements synchronisés par l'administrateur.
 */
object SchoolDirectory {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PAREN_SIGLE_REGEX = Regex("\\(([A-Za-z0-9\\-]+)\\)")

    val BUILT_IN_SCHOOLS_BY_CITY: LinkedHashMap<String, List<String>> = linkedMapOf(
        "Ouagadougou" to listOf(
            "Prytanée Militaire de Kadiogo (PMK)",
            "Lycée Scientifique National de Ouagadougou (LSNO)",
            "Établissement Gabriel Taborin (EGT)",
            "Collège Notre-Dame de Kologh-Naaba (CNDK)",
            "Collège Jean-Baptiste de la Salle (CJBS)",
            "Complexe Scolaire Sainte-Famille (CSSF)",
            "Lycée Saint-Joseph Moukassa (LSJM)",
            "Lycée Technique National Aboubacar Sangoulé Lamizana (LTN-ASL)",
            "Lycée Philippe Zinda Kaboré (LPZK)",
            "Lycée Nelson Mandela (LNM)",
            "Lycée Marien N'Gouabi (LMN)",
            "Lycée Mixte de Gounghin (LMG)",
            "Lycée Bogodogo (LB)",
            "Lycée Professionnel Régional du Centre (LPRC)",
            "Lycée Professionnel Dr Bruno Buchwieser (LPBB)",
            "Lycée Privé Technique et Professionnel Madiba (LPTPM)",
            "Centre de Formation Professionnelle Don Bosco (CFP-DB)",
            "Lycée Municipal Bambata (LMB)",
            "Lycée Municipal de Sig-Noghin (LMSN)",
            "Lycée Municipal de Paspanga (LMP)",
            "Lycée Municipal de Kilwin (LMK)",
            "Lycée Municipal Vénégré (LMV)",
            "Lycée Song-Taaba (LST)",
            "Lycée de Baoghin (LB)",
            "Lycée Privé Le Réveil (LPR)",
            "Lycée Privé Le Faso (LPF)",
            "Lycée Privé Barak Obama (LPBO)",
            "Lycée Privé Arc-en-Ciel (LPAC)",
            "Lycée Privé Ben Sina (LPBS)",
            "Lycée Privé Technique Hakili (LPTH)",
            "Lycée Privé Technique Saint-Michel (LPTSM)",
            "Lycée Privé Technique Joseph Le Charpentier (LPTJC)"
        ),
        "Bobo-Dioulasso" to listOf(
            "Lycée Scientifique National de Bobo-Dioulasso (LSNB)",
            "Collège de Tounouma Garçons (CTG)",
            "Lycée Sainte-Marie de Tounouma (LSMT)",
            "Lycée Ouézzin Coulibaly (LOC)",
            "Lycée Technique Amilcar Cabral (LTAC)",
            "Lycée Municipal Vinama Thiémounou Djibril (LMVTD)",
            "Lycée Municipal de Bobo-Dioulasso (LMBD)",
            "Lycée Provincial du Houet (LPH)",
            "Lycée Mollo Sanou (LMS)",
            "Lycée Mixte d'Accart-Ville (LMAV)",
            "Lycée Professionnel Régional Guimbi Ouattara (LPRGO)",
            "Lycée Privé Al Barka du Faso (LPABF)",
            "Groupe Scolaire Jean Paul II Lafiaso (GSJP2)",
            "Centre de Formation Professionnelle Don Bosco (CFP-DB)",
            "Institut Privé de Formation Professionnelle (IPFP)",
            "Lycée Privé Notre-Dame de la Paix (LPNDP)",
            "Lycée Privé Mont Horeb (LPMH)",
            "Lycée Privé de la Nativité (LPN)",
            "Lycée Privé Technique Classique (LPTC)",
            "Lycée Privé Danabon II (LPD2)",
            "Petit Séminaire de Nasso (PSN)"
        ),
        "Koudougou" to listOf(
            "Lycée Saint-Augustin (LSA)",
            "Lycée Sainte-Monique (LSM)",
            "Lycée Scientifique Régional de Koudougou (LSRK)",
            "Lycée Provincial de Koudougou (LPK)",
            "Lycée Technique Provincial de Koudougou (LTPK)",
            "Lycée Municipal de Koudougou (LMK)",
            "Groupe Scolaire Adéodatus (GSA)",
            "Établissement Polyvalent Assomption (EPA)",
            "Lycée Privé Technique Moderne de Koudougou (LPTMK)",
            "Lycée Privé Technique Buud Yam (LPTBY)",
            "Lycée Privé Wend-Panga (LPWP)",
            "Lycée Privé Évangélique de Koudougou (LPEK)"
        ),
        "Kaya" to listOf(
            "Lycée Provincial Moussa Kargougou de Kaya (PMKK)",
            "Lycée Scientifique Régional de Kaya (LSRK)",
            "Lycée Professionnel Régional de Kaya (LPRK)",
            "Lycée Professionnel Dr Joseph Issoufou Conombo (LPR-JIC)",
            "Lycée Technique Provincial de Kaya (LTPK)",
            "Lycée Municipal de Kaya (LMK)",
            "Lycée Privé Saint-Cyprien (LPSC)",
            "Collège Privé Sainte-Thérèse d'Avila (CPSTA)",
            "Lycée Privé La Source de Kaya (LPSK)",
            "Lycée Privé Wend-Manegda (LPWM)",
            "Lycée Privé Bénéwendé (LPB)",
            "Lycée Privé Évangélique de Kaya (LPEK)",
            "Collège Privé Protestant de Kaya (CPP)",
            "Lycée Privé Moderne de Kaya (LPMK)",
            "Lycée Privé Béthanie de Kaya (LPBK)",
            "Lycée Privé Naaba Koanga de Kaya (LPNK)",
            "Lycée Privé Franco-Arabe Al-Houda de Kaya (LPFAH)",
            "Lycée Privé Bangré de Kaya (LPBaK)",
            "Collège d'Enseignement Général de Kaya (CEG-K)",
            "Lycée Départemental de Boussouma",
            "Lycée Départemental de Barsalogho",
            "Lycée Départemental de Pissila",
            "Lycée Départemental de Mané",
            "Lycée Départemental de Korsimoro"
        ),
        "Ouahigouya" to listOf(
            "Lycée Yamwaya (LY)",
            "Lycée Yadéga de Ouahigouya (LYO)",
            "Collège Sainte-Marie de Ouahigouya (CSMO)",
            "Lycée Scientifique Régional de Ouahigouya (LSRO)",
            "Lycée Provincial du Yatenga (LPY)",
            "Lycée Technique Régional de Ouahigouya (LTRO)",
            "Lycée Municipal de Ouahigouya (LMO)",
            "Lycée Privé Al-Houda (LPAH)",
            "Lycée Privé Évangélique de Ouahigouya (LPEO)",
            "Lycée Privé Wend-Kouni (LPWK)",
            "Lycée Privé La Grâce (LPLG)"
        ),
        "Banfora" to listOf(
            "Lycée Sainte-Thérèse de Banfora (LSTB)",
            "Lycée Scientifique Régional de Banfora (LSRB)",
            "Lycée Provincial Lompolo Koné (LPLK)",
            "Lycée Technique Provincial de Banfora (LTPB)",
            "Lycée Municipal de Banfora (LMB)",
            "Lycée Privé Louis Querbes (LPLQ)",
            "Lycée Privé Saint-Augustin (LPSA)",
            "Groupe Scolaire Béthel (GSB)",
            "Lycée Privé Espoir de Banfora (LPEB)",
            "Lycée Privé Moderne Technique (LPMT)",
            "Cours Privé Mafienka Sirima (CPMS)"
        ),
        "Dédougou" to listOf(
            "Lycée Provincial de Dédougou (LPD)",
            "Lycée Scientifique Régional de Dédougou (LSRD)",
            "Collège Privé Saint-Gabriel (CPSG)",
            "Lycée Technique Provincial de Dédougou (LTPD)",
            "Lycée Municipal de Dédougou (LMD)",
            "Lycée Privé Sainte-Cécile (LPSC)",
            "Lycée Privé Technique Saint-Augustin (LPTSA)",
            "Lycée Privé Technique Béthel (LPTB)",
            "Lycée Privé Technique Saint-Jérôme (LPTSJ)",
            "Lycée Privé Technique Tieminin (LPTT)",
            "Lycée Privé Espoir de Dédougou (LPED)",
            "Lycée Privé La Référence (LPLR)",
            "Lycée Privé Évangélique Eben-Ezer (LPEE)"
        ),
        "Tenkodogo" to listOf(
            "Lycée Rialé (LR)",
            "Lycée Scientifique Régional de Tenkodogo (LSRT)",
            "Collège Privé Catholique Saint-François Xavier (CPCSFX)",
            "Lycée Technique Provincial de Tenkodogo (LTPT)",
            "Lycée Municipal de Tenkodogo (LMT)",
            "Lycée Privé Wendtoyan (LPW)",
            "Lycée Privé Évangélique de Tenkodogo (LPET)",
            "Lycée Privé La Réussite (LPLR)"
        ),
        "Fada N'Gourma" to listOf(
            "Lycée Diaba Lompo (LDL)",
            "Lycée Scientifique Régional de Fada N'Gourma (LSRFG)",
            "Collège Privé Catholique Sainte-Agnès (CPCSA)",
            "Lycée Privé Catholique Herbert Ott (LPCHO)",
            "Lycée Technique Privé La Source du Savoir (LTPLSS)",
            "Lycée Municipal de Fada N'Gourma (LMFG)",
            "Collège Privé Islamique Al-Ilm (CPIAI)",
            "Lycée Privé Marie N'Diaye (LPMN)",
            "Lycée Privé Bénéwendé (LPB)",
            "Lycée Privé Fondacio (LPF)"
        ),
        "Gaoua" to listOf(
            "Lycée Provincial Bafuji (LPB)",
            "Lycée Scientifique Régional de Gaoua (LSRG)",
            "Atelier du Frère Bernard - École des Métiers (AFB-EM)",
            "Lycée Privé Joseph Ki-Zerbo de Gaoua (LPJKG)",
            "Lycée Municipal de Gaoua (LMG)",
            "Lycée Privé Saint-François d'Assise (LPSFA)",
            "Lycée Privé Falahia (LPF)"
        ),
        "Dori" to listOf(
            "Lycée Provincial de Dori (LPD)",
            "Lycée Scientifique Régional de Dori (LSRD)",
            "Lycée Technique Provincial de Dori (LTPD)",
            "Lycée Municipal de Dori (LMD)",
            "Collège Privé Catholique Saint-Kisito (CPCSK)",
            "Lycée Privé Franco-Arabe de Dori (LPFAD)",
            "Collège d'Enseignement Général de Dori (CEG-D)"
        ),
        "Ziniaré" to listOf(
            "Centre de Formation Professionnelle de Référence de Ziniaré (CFPR-Z)",
            "Lycée Bassy (LB)",
            "Lycée Scientifique Régional de Ziniaré (LSRZ)",
            "Lycée Provincial de Ziniaré (LPZ)",
            "Lycée Municipal de Ziniaré (LMZ)",
            "Lycée Privé Sainte-Hélène (LPSH)",
            "Lycée Privé Évangélique de Ziniaré (LPEZ)"
        ),
        "Manga" to listOf(
            "Lycée Provincial de Manga (LPM)",
            "Lycée Scientifique Régional de Manga (LSRM)",
            "Collège Privé Catholique Notre-Dame de l'Espérance (CPCNDE)",
            "Lycée Municipal de Manga (LMM)",
            "Collège Privé Nonglom (CPN)",
            "Collège Privé Teel-Taaba (CPTT)"
        ),
        "Koupéla" to listOf(
            "Lycée Provincial de Koupéla (LPK)",
            "Collège Privé Sainte-Famille de Koupéla (CPSFK)",
            "Lycée Technique Privé de Koupéla (LTPK)",
            "Lycée Municipal de Koupéla (LMK)"
        ),
        "Pouytenga" to listOf(
            "Lycée Provincial de Pouytenga (LPP)",
            "Lycée Privé Sainte-Marie de Pouytenga (LPSMP)",
            "Lycée Privé Technique Moderne de Pouytenga (LPTMP)",
            "Lycée Municipal de Pouytenga (LMP)",
            "Lycée Privé Wend-Panga (LPWP)"
        ),
        "Houndé" to listOf(
            "Lycée Provincial du Tuy (LPT)",
            "Lycée Municipal de Houndé (LMH)",
            "Lycée Privé Évangélique de Houndé (LPEH)",
            "Lycée Privé Technique de Houndé (LPTH)"
        ),
        "Pô" to listOf(
            "Lycée Provincial du Nahouri (LPN)",
            "Collège Privé Catholique Saint-Charles Lwanga (CPCSCL)",
            "Lycée Municipal de Pô (LMP)",
            "Lycée Privé Technique de Pô (LPTP)"
        ),
        "Léo" to listOf(
            "Lycée Provincial de la Sissili (LPS)",
            "Lycée Municipal de Léo (LML)",
            "Collège Privé Catholique de Léo (CPCL)",
            "Lycée Privé Évangélique de Léo (LPEL)"
        ),
        "Yako" to listOf(
            "Lycée Provincial du Passoré (LPP)",
            "Collège Privé Sainte-Marie de Yako (CPSMY)",
            "Lycée Municipal de Yako (LMY)",
            "Lycée Privé Technique de Yako (LPTY)"
        ),
        "Kongoussi" to listOf(
            "Aspirat Notre-Dame du Lac Bam (ANDLB)",
            "Lycée Provincial du Bam (LPB)",
            "Lycée Municipal de Kongoussi (LMK)",
            "Lycée Privé Wend-Yam (LPWY)"
        ),
        "Tougan" to listOf(
            "Lycée Provincial du Sourou (LPS)",
            "Collège Privé l'Annonciation (CPA)",
            "Lycée Privé de l'Avenir (LPA)",
            "Lycée Privé Les Professionnels de Tougan (LPLPT)",
            "Lycée Privé La Grâce (LPLG)"
        ),
        "Nouna" to listOf(
            "Lycée Provincial de la Kossi (LPK)",
            "Collège Privé Charles Lwanga (CPCL)",
            "Lycée Privé Évangélique La Grâce (LPELG)",
            "Centre de Formation Professionnelle de Nouna (CFPN)"
        ),
        "Boromo" to listOf(
            "Lycée Provincial des Balé (LPB)",
            "Lycée Privé Tégawendé (LPT)",
            "Lycée Privé Technique Dofinimido Kadéoua (LPTDK)",
            "Lycée Privé Évangélique de Boromo (LPEB)"
        ),
        "Réo" to listOf(
            "Lycée Provincial du Sanguié (LPS)",
            "Collège Privé Sainte-Thérèse de Réo (CPSTR)",
            "Lycée Municipal de Réo (LMR)"
        ),
        "Gourcy" to listOf(
            "Lycée Provincial du Zondoma (LPZ)",
            "Lycée Municipal de Gourcy (LMG)",
            "Lycée Privé Évangélique de Gourcy (LPEG)"
        ),
        "Boulsa" to listOf(
            "Lycée Provincial du Namentenga (LPN)",
            "Collège Privé Catholique de Boulsa (CPCB)",
            "Lycée Municipal de Boulsa (LMB)",
            "Lycée Privé Technique de Boulsa (LPTB)"
        ),
        "Diébougou" to listOf(
            "Lycée Provincial de la Bougouriba (LPB)",
            "Collège Privé Sainte-Thérèse de Diébougou (CPSTD)",
            "Lycée Municipal de Diébougou (LMD)"
        ),
        "Orodara" to listOf(
            "Lycée Provincial du Kénédougou (LPK)",
            "Lycée Privé La Constellation du Savoir (LPLCS)",
            "Lycée Municipal d'Orodara (LMO)"
        ),
        "Solenzo" to listOf(
            "Lycée Provincial des Banwa (LPB)",
            "Lycée Municipal de Solenzo (LMS)"
        ),
        "Toma" to listOf(
            "Lycée Provincial du Nayala (LPN)",
            "Collège Privé Sacré-Cœur de Toma (CPSCT)",
            "Lycée Privé Lumière (LPL)",
            "Lycée Privé Paré Issa (LPPI)"
        ),
        "Djibo" to listOf(
            "Lycée Provincial du Soum (LPS)",
            "Lycée Municipal de Djibo (LMD)"
        ),
        "Bogandé" to listOf(
            "Lycée Provincial de la Gnagna (LPG)",
            "Collège Privé Catholique de Bogandé (CPCB)",
            "Lycée Municipal de Bogandé (LMB)"
        ),
        "Dano" to listOf(
            "Lycée Provincial du Ioba (LPI)",
            "Collège Privé Saint-Joseph de Dano (CPSJD)",
            "Lycée Municipal de Dano (LMD)"
        ),
        "Garango" to listOf(
            "Lycée Provincial de Garango (LPG)",
            "Collège Privé Sainte-Famille de Garango (CPSFG)",
            "Lycée Municipal de Garango (LMG)",
            "Lycée Privé Évangélique de Garango (LPEG)"
        ),
        "Kombissiri" to listOf(
            "Lycée Provincial du Bazèga (LPB)",
            "Collège Privé Catholique Sainte-Thérèse (CPCST)",
            "Lycée Municipal de Kombissiri (LMK)",
            "Lycée Privé Wend-Panga (LPWP)"
        ),
        "Sapouy" to listOf(
            "Lycée Provincial du Ziro (LPZ)",
            "Lycée Municipal de Sapouy (LMS)",
            "Lycée Privé le Succès de Sapouy (LPSS)",
            "Collège d'Enseignement Général de Taré (CEG-T)"
        ),
        "Boussé" to listOf(
            "Lycée Provincial du Kourwéogo (LPK)",
            "Lycée Municipal de Boussé (LMB)",
            "Collège Privé Catholique de Boussé (CPCB)",
            "Lycée Privé Évangélique de Boussé (LPEB)"
        ),
        "Titao" to listOf(
            "Lycée Provincial du Loroum (LPL)",
            "Lycée Municipal de Titao (LMT)",
            "Collège Privé Catholique de Titao (CPCT)"
        ),
        "Yalgo" to listOf(
            "Lycée Départemental de Yalgo (LDY)",
            "Collège d'Enseignement Général de Yalgo (CEG-Y)"
        ),
        "Pama" to listOf(
            "Lycée Provincial de la Kompienga (LPK)",
            "Lycée Privé Diéma de Pama (LPDP)",
            "Lycée Municipal de Pama (LMP)"
        ),
        "Diapaga" to listOf(
            "Lycée Provincial de la Tapoa (LPT)",
            "Lycée Privé Moderne de Diapaga (LPMD)",
            "Lycée Privé Banfandi de Diapaga (LPBD)",
            "Lycée Privé Tin Fi (LPTF)",
            "Collège Privé la Grâce Excédante (CPLGE)"
        ),
        "Gayéri" to listOf(
            "Lycée Provincial de la Komondjari (LPK)",
            "Lycée Privé Catholique Saint-Albert le Grand (LPCSAG)",
            "Lycée Privé Tin-Tua de Gayéri (LPTTG)",
            "Collège Privé Bon Berger de Gayéri (CPBBG)"
        ),
        "Sebba" to listOf(
            "Lycée Provincial du Yagha (LPY)",
            "Lycée Municipal de Sebba (LMS)",
            "Collège d'Enseignement Général de Sebba (CEG-S)"
        ),
        "Gorom-Gorom" to listOf(
            "Lycée Provincial de l'Oudalan (LPO)",
            "Lycée Municipal de Gorom-Gorom (LMGG)",
            "Collège d'Enseignement Général de Gorom-Gorom (CEG-GG)"
        ),
        "Zorgho" to listOf(
            "Lycée Provincial du Ganzourgou (LPG)",
            "Lycée Privé Technique Espoir de Zorgho (LPTEZ)",
            "Lycée Municipal de Zorgho (LMZ)",
            "Collège Privé Catholique de Zorgho (CPCZ)"
        ),
        "Bittou" to listOf(
            "Lycée Départemental de Bittou (LDB)",
            "Lycée Privé Philadelphie de Bittou (LPPB)",
            "Collège Privé Yennenga de Bittou (CPYB)",
            "Collège Privé Sabil El Nadjah (CPSEN)"
        ),
        "Niangoloko" to listOf(
            "Lycée Départemental de Niangoloko (LDN)",
            "Collège Privé Catholique de Niangoloko (CPCN)",
            "Lycée Privé la Voie du Succès (LPVS)"
        ),
        "Zabré" to listOf(
            "Lycée Départemental de Zabré (LDZ)",
            "Collège Privé Catholique de Zabré (CPCZ)",
            "Lycée Privé Évangélique de Zabré (LPEZ)"
        ),
        "Batié" to listOf(
            "Lycée Provincial du Noumbiel (LPN)",
            "Lycée Municipal de Batié (LMB)",
            "Collège Privé Catholique de Batié (CPCB)"
        ),
        "Sindou" to listOf(
            "Lycée Provincial de la Léraba (LPL)",
            "Lycée Municipal de Sindou (LMS)",
            "Collège Privé Catholique de Sindou (CPCS)"
        )
    )

    // Alias historiques / abrégés reconnus lors de la frappe
    private val EXTRA_ALIASES_BY_NORMALIZED_SCHOOL = mapOf(
        "lycee bogodogo" to listOf("lbo", "lb"),
        "lycee philippe zinda kabore" to listOf("lpzk", "pzk", "zinda"),
        "lycee technique national aboubacar sangoule lamizana" to listOf("ltn", "ltnasl", "ltn-asl", "sangoule", "lamizana"),
        "prytanee militaire de kadiogo" to listOf("pmk", "prytanee", "kadiogo"),
        "lycee ouezzin coulibaly" to listOf("loc", "ouezzin"),
        "lycee provincial lompolo kone" to listOf("lplk", "lycee provincial de banfora", "lompolo"),
        "college prive sainte therese d avila" to listOf("cpsta", "sainte therese", "ste therese"),
        "lycee professionnel dr joseph issoufou conombo" to listOf("lpr-jic", "lprjic", "conombo"),
        "lycee provincial moussa kargougou de kaya" to listOf("pmkk", "lpmkk", "lpk", "moussa kargougou", "provincial de kaya"),
        "lycee scientifique regional de kaya" to listOf("lsrk", "scientifique kaya"),
        "lycee professionnel regional de kaya" to listOf("lprk", "professionnel kaya")
    )

    val CITIES: List<String>
        get() = getAllCities()

    val ALL_SCHOOLS: List<String>
        get() = (BUILT_IN_SCHOOLS_BY_CITY.values.flatten() +
            RemoteSchoolsManager.getCustomSchoolsSnapshot().values.flatten() +
            listOf("Autre établissement"))
            .distinctBy { normalizeForComparison(it) }

    fun getAllCities(customMap: Map<String, List<String>> = RemoteSchoolsManager.getCustomSchoolsSnapshot()): List<String> {
        val ordered = LinkedHashMap<String, String>()
        BUILT_IN_SCHOOLS_BY_CITY.keys.forEach { city ->
            ordered.putIfAbsent(normalizePlain(city), city)
        }
        customMap.keys.forEach { customCity ->
            val trimmed = customCity.trim()
            if (trimmed.isNotBlank() && !trimmed.equals("Autre ville", ignoreCase = true)) {
                ordered.putIfAbsent(normalizePlain(trimmed), trimmed)
            }
        }
        return ordered.values.toList() + "Autre ville"
    }

    fun canonicalizeCityName(city: String?): String {
        val raw = city?.trim().orEmpty()
        if (raw.isBlank()) return ""
        val norm = normalizePlain(raw)
        val builtInMatch = BUILT_IN_SCHOOLS_BY_CITY.keys.firstOrNull { normalizePlain(it) == norm }
        if (builtInMatch != null) return builtInMatch
        val customMatch = RemoteSchoolsManager.getCustomSchoolsSnapshot().keys.firstOrNull {
            normalizePlain(it) == norm
        }
        return customMatch ?: raw
    }

    fun getBuiltInSchoolsForCity(
        city: String?,
        hiddenMap: Map<String, List<String>> = RemoteSchoolsManager.getHiddenBuiltInSnapshot()
    ): List<String> {
        val normCity = normalizePlain(city.orEmpty())
        if (normCity.isBlank()) return emptyList()
        val matchedKey = BUILT_IN_SCHOOLS_BY_CITY.keys.firstOrNull { key ->
            val nk = normalizePlain(key)
            nk == normCity || nk.contains(normCity) || normCity.contains(nk)
        } ?: return emptyList()
        val hiddenSet = hiddenMap.entries
            .filter { (k, _) ->
                val nk = normalizePlain(k)
                nk == normCity || nk.contains(normCity) || normCity.contains(nk)
            }
            .flatMap { it.value }
            .map { normalizeForComparison(it) }
            .toSet()
        return BUILT_IN_SCHOOLS_BY_CITY[matchedKey].orEmpty()
            .filterNot { hiddenSet.isNotEmpty() && normalizeForComparison(it) in hiddenSet }
    }

    /**
     * Retourne les établissements d'une ville (intégrés + ajoutés par l'admin dans le Cloud),
     * sans doublons. Lorsque [strictCity] vaut true (cas de l'inscription), seuls les établissements
     * de la ville sélectionnée sont proposés.
     */
    fun getSchoolsForCity(
        city: String?,
        strictCity: Boolean = false,
        customMap: Map<String, List<String>> = RemoteSchoolsManager.getCustomSchoolsSnapshot(),
        hiddenMap: Map<String, List<String>> = RemoteSchoolsManager.getHiddenBuiltInSnapshot()
    ): List<String> {
        val normTarget = normalizePlain(city.orEmpty())
        if (normTarget.isBlank() || normTarget == "autre ville") {
            return if (strictCity) emptyList() else ALL_SCHOOLS
        }

        val builtIn = getBuiltInSchoolsForCity(city, hiddenMap = hiddenMap)
        val customForCity = customMap.entries
            .filter { (k, _) ->
                val nk = normalizePlain(k)
                nk == normTarget || nk.contains(normTarget) || normTarget.contains(nk)
            }
            .flatMap { it.value }

        val citySchools = (builtIn + customForCity).distinctBy { normalizeForComparison(it) }
        if (strictCity) return citySchools

        if (citySchools.isEmpty()) return ALL_SCHOOLS
        val cityNormSet = citySchools.map { normalizeForComparison(it) }.toSet()
        val rest = ALL_SCHOOLS.filterNot { normalizeForComparison(it) in cityNormSet }
        return citySchools + rest
    }

    /**
     * Recherche intelligente des villes (insensible aux accents et abréviations comme "ouaga" -> Ouagadougou).
     */
    fun searchCities(
        query: String,
        customMap: Map<String, List<String>> = RemoteSchoolsManager.getCustomSchoolsSnapshot()
    ): List<String> {
        val all = getAllCities(customMap)
        val clean = normalizePlain(query)
        if (clean.isBlank()) return all
        val matches = all.filter { city ->
            if (city == "Autre ville") return@filter false
            val normCity = normalizePlain(city)
            normCity.contains(clean) ||
                (clean == "bobo" && normCity.startsWith("bobo")) ||
                (clean == "ouaga" && normCity.startsWith("ouaga")) ||
                (clean == "fada" && normCity.startsWith("fada")) ||
                (clean == "gorom" && normCity.startsWith("gorom"))
        }
        return matches.sortedWith(
            compareBy<String>(
                { !normalizePlain(it).startsWith(clean) },
                { it }
            )
        )
    }

    /**
     * Recherche dynamique et intelligente des établissements (par nom, mots partiels ou sigle).
     * Avec [strictCity] = true (par défaut pour l'inscription), ne suggère QUE les établissements
     * appartenant à la ville choisie par l'élève.
     */
    fun searchSchools(
        query: String,
        city: String? = null,
        strictCity: Boolean = true,
        customMap: Map<String, List<String>> = RemoteSchoolsManager.getCustomSchoolsSnapshot(),
        hiddenMap: Map<String, List<String>> = RemoteSchoolsManager.getHiddenBuiltInSnapshot()
    ): List<String> {
        val cleanQuery = query.trim()
        val baseList = getSchoolsForCity(
            city = city,
            strictCity = strictCity,
            customMap = customMap,
            hiddenMap = hiddenMap
        )
        if (cleanQuery.isBlank()) {
            return if (strictCity) baseList else baseList
        }

        val normQuery = normalizeSearchQuery(cleanQuery)
        val compactQuery = normQuery.replace(Regex("[\\s\\-]+"), "")
        val queryTokens = normQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

        val scored = baseList.mapNotNull { school ->
            if (school == "Autre établissement") return@mapNotNull null
            val score = scoreMatch(school, normQuery, compactQuery, queryTokens)
            if (score > 0) score to school else null
        }.sortedWith(compareByDescending<Pair<Int, String>> { it.first }.thenBy { it.second })

        return if (scored.isNotEmpty()) {
            scored.map { it.second }
        } else if (!strictCity) {
            listOf(cleanQuery, "Autre établissement")
        } else {
            emptyList()
        }
    }

    fun extractSigle(schoolDisplay: String): String {
        return PAREN_SIGLE_REGEX.find(schoolDisplay)?.groupValues?.getOrNull(1)?.uppercase().orEmpty()
    }

    internal fun normalizeForComparison(raw: String): String {
        val withoutParen = PAREN_SIGLE_REGEX.replace(raw, " ")
        return normalizePlain(withoutParen)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizePlain(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase()
            .replace("'", " ")
            .replace("’", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeSearchQuery(raw: String): String {
        return normalizePlain(raw)
            .replace(Regex("\\bst\\.?\\b"), "saint")
            .replace(Regex("\\bste\\.?\\b"), "sainte")
            .replace(Regex("\\bnd\\b"), "notre dame")
            .replace(Regex("\\blyc\\.?\\b"), "lycee")
            .replace(Regex("\\bcol\\.?\\b"), "college")
            .replace(Regex("\\bprof\\.?\\b"), "professionnel")
            .replace(Regex("\\btech\\.?\\b"), "technique")
    }

    private fun scoreMatch(
        school: String,
        normQuery: String,
        compactQuery: String,
        queryTokens: List<String>
    ): Int {
        val sigleRaw = extractSigle(school)
        val normSigle = normalizePlain(sigleRaw)
        val compactSigle = normSigle.replace(Regex("[\\s\\-]+"), "")
        val normName = normalizeSearchQuery(PAREN_SIGLE_REGEX.replace(school, " "))
        val compactName = normName.replace(Regex("[\\s\\-]+"), "")
        val nameWords = normName.split(Regex("[\\s\\-]+")).filter { it.isNotBlank() }

        // Build auto initials from major words + full words
        val majorInitials = nameWords
            .filter { it !in setOf("de", "du", "des", "la", "le", "les", "d", "l", "et", "en") }
            .joinToString("") { it.take(1) }
        val allInitials = nameWords.joinToString("") { it.take(1) }
        val extraAliases = EXTRA_ALIASES_BY_NORMALIZED_SCHOOL[normalizeForComparison(school)].orEmpty()
        val sigleCandidates = (listOf(compactSigle, majorInitials, allInitials) +
            extraAliases.map { it.replace("-", "") })
            .filter { it.isNotBlank() }
            .distinct()

        // 1. Exact sigle match (e.g., "LPRK", "LPZK", "PMK", "CNDK", "LTN-ASL")
        if (compactQuery.isNotEmpty() && (
                compactSigle == compactQuery ||
                    extraAliases.any { it.replace("-", "") == compactQuery }
            )
        ) {
            return 1000
        }

        // 2. Sigle or official initials start with query (e.g., "LPR" -> "LPRK", "LP" -> "LPZK")
        if (compactQuery.length >= 2 && sigleCandidates.any { it.startsWith(compactQuery) }) {
            return 880
        }

        // 3. Typo-tolerant sigle matching (e.g., "LRPK" -> "LPRK", "LZPK" -> "LPZK", "LTNALS" -> "LTN-ASL")
        if (compactQuery.length >= 3) {
            var bestFuzzySigleScore = 0
            for (cand in sigleCandidates) {
                if (cand.length < 2) continue
                val dist = damerauLevenshtein(compactQuery, cand)
                val sameLenBonus = if (cand.length == compactQuery.length) 30 else 0
                val sameEdgesBonus = if (cand.first() == compactQuery.first() && cand.last() == compactQuery.last()) 20 else 0
                val exactSigleBonus = if (cand == compactSigle) 25 else 0

                when {
                    dist == 1 -> {
                        val score = 780 + sameLenBonus + sameEdgesBonus + exactSigleBonus
                        if (score > bestFuzzySigleScore) bestFuzzySigleScore = score
                    }
                    dist == 2 && cand.length >= 5 && compactQuery.length >= 5 &&
                        cand.first() == compactQuery.first() && cand.last() == compactQuery.last() -> {
                        val score = 620 + sameLenBonus + sameEdgesBonus + exactSigleBonus
                        if (score > bestFuzzySigleScore) bestFuzzySigleScore = score
                    }
                }
            }
            if (bestFuzzySigleScore > 0) return bestFuzzySigleScore
        }

        // 4. Name starts cleanly with query or any significant word starts with query
        if (normName.startsWith(normQuery)) return 750
        if (nameWords.any { it.startsWith(normQuery) }) return 660

        // 5. All query tokens match words/substrings, sigle parts, or close typos (e.g., "zinda", "bogodogo", "ouezzin")
        if (queryTokens.isNotEmpty() && queryTokens.all { tok ->
                normName.contains(tok) ||
                    normSigle.contains(tok) ||
                    extraAliases.any { it.contains(tok) } ||
                    (tok.length >= 4 && nameWords.any { word ->
                        val maxDist = if (tok.length >= 7) 2 else 1
                        word.length >= 3 && damerauLevenshtein(tok, word) <= maxDist
                    })
            }
        ) {
            return 500 + (queryTokens.size * 20)
        }

        // 6. Fallback substring or close typo match on compact representation
        if (compactQuery.length >= 3 && (compactName.contains(compactQuery) || compactSigle.contains(compactQuery))) {
            return 350
        }

        return 0
    }

    private fun damerauLevenshtein(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j

        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(
                    dp[i - 1][j] + 1,      // deletion
                    dp[i][j - 1] + 1,      // insertion
                    dp[i - 1][j - 1] + cost // substitution
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, dp[i - 2][j - 2] + cost) // transposition
                }
                dp[i][j] = best
            }
        }
        return dp[n][m]
    }
}
