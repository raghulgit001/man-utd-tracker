package com.manutd.tracker.data

import com.manutd.tracker.R
import java.util.Locale

object CrestResolver {
    fun resForTeam(name: String): Int {
        val n = name.lowercase(Locale.ENGLISH)
        return when {
            n.contains("united") && n.contains("manchester") || n == "man utd" || n == "mun" -> R.drawable.crest_man_utd
            n.contains("city") && n.contains("manchester") || n == "man city" -> R.drawable.crest_man_city
            n.contains("arsenal") -> R.drawable.crest_arsenal
            n.contains("brighton") -> R.drawable.crest_brighton
            n.contains("liverpool") -> R.drawable.crest_liverpool
            n.contains("villa") -> R.drawable.crest_aston_villa
            n.contains("leeds") -> R.drawable.crest_leeds
            n.contains("brentford") -> R.drawable.crest_brentford
            n.contains("chelsea") -> R.drawable.crest_chelsea
            n.contains("hull") -> R.drawable.crest_hull
            n.contains("newcastle") -> R.drawable.crest_newcastle
            n.contains("tottenham") || n.contains("spurs") -> R.drawable.crest_tottenham
            n.contains("bournemouth") -> R.drawable.crest_bournemouth
            n.contains("forest") -> R.drawable.crest_nottm_forest
            n.contains("everton") -> R.drawable.crest_everton
            n.contains("sunderland") -> R.drawable.crest_sunderland
            n.contains("coventry") -> R.drawable.crest_coventry
            n.contains("fulham") -> R.drawable.crest_fulham
            n.contains("palace") -> R.drawable.crest_crystal_palace
            n.contains("ipswich") -> R.drawable.crest_ipswich
            n.contains("bayern") -> R.drawable.crest_bayern
            n.contains("atlético") || n.contains("atletico") -> R.drawable.crest_atletico_madrid
            n.contains("roma") -> R.drawable.crest_roma
            n.contains("sporting") -> R.drawable.crest_sporting_cp
            n.contains("leipzig") -> R.drawable.crest_rb_leipzig
            n.contains("villarreal") -> R.drawable.crest_villarreal
            n.contains("como") -> R.drawable.crest_como
            n.contains("sabah") -> R.drawable.crest_sabah
            n.contains("shakhtar") -> R.drawable.crest_shakhtar
            n.contains("barcelona") -> R.drawable.crest_barcelona
            n.contains("real madrid") -> R.drawable.crest_real_madrid
            n.contains("psg") || n.contains("paris") -> R.drawable.crest_psg
            else -> R.drawable.crest_man_utd
        }
    }

    fun shortName(name: String): String {
        return when {
            name.contains("Manchester United", true) -> "MAN UTD"
            name.contains("Manchester City", true) -> "MAN CITY"
            name.contains("Nottingham Forest", true) -> "FOREST"
            name.contains("Brighton", true) -> "BRIGHTON"
            name.contains("Crystal Palace", true) -> "PALACE"
            name.contains("Tottenham", true) -> "SPURS"
            name.contains("Aston Villa", true) -> "VILLA"
            name.contains("Newcastle", true) -> "NEWCASTLE"
            name.contains("Bournemouth", true) -> "B'MOUTH"
            name.contains("Sunderland", true) -> "SUNDERLAND"
            name.contains("Atlético", true) || name.contains("Atletico", true) -> "ATLÉTICO"
            name.contains("RB Leipzig", true) -> "LEIPZIG"
            name.contains("Sporting", true) -> "SPORTING"
            name.contains("Bayern", true) -> "BAYERN"
            else -> name.uppercase(Locale.ENGLISH)
        }
    }

    fun compactName(name: String): String {
        return when {
            name.contains("Manchester United", true) -> "MUN"
            name.contains("Manchester City", true) -> "MCI"
            name.contains("Nottingham Forest", true) -> "NFO"
            name.contains("Sunderland", true) -> "SUN"
            name.contains("Brighton", true) -> "BHA"
            name.contains("Newcastle", true) -> "NEW"
            name.contains("Aston Villa", true) -> "AVL"
            name.contains("Liverpool", true) -> "LIV"
            name.contains("Chelsea", true) -> "CHE"
            name.contains("Arsenal", true) -> "ARS"
            name.contains("Tottenham", true) -> "TOT"
            name.contains("Crystal Palace", true) -> "CRY"
            name.contains("Coventry", true) -> "COV"
            name.contains("Bayern", true) -> "BAY"
            name.contains("Villarreal", true) -> "VIL"
            name.contains("Sporting", true) -> "SCP"
            name.contains("RB Leipzig", true) -> "RBL"
            else -> name.take(3).uppercase(Locale.ENGLISH)
        }
    }
}
