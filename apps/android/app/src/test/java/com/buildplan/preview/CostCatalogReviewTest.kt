package com.buildplan.preview

import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import org.junit.Assert.*
import org.junit.Test

class CostCatalogReviewTest {
    @Test fun categorySearchUnderstandsTheWorkAndTheOldCategoryNames() {
        assertTrue(CostCatalog.matches("walls", "Ściany i nadproża", "zaprawa pustak"))
        assertTrue(CostCatalog.matches("heating", "Ogrzewanie", "CIEPLA pompa"))
        assertTrue(CostCatalog.matches("drywall", "Sucha zabudowa", "płyty G-K"))
        assertTrue(CostCatalog.matches("transport", "Dostawy i przewóz", "Transport"))
        assertTrue(CostCatalog.matches("site_utilities", "Prąd i woda na budowie", "media"))
        assertTrue(CostCatalog.matches("site_garden", "Ogród", "brama wjazdowa"))
        assertFalse(CostCatalog.matches("site_garden", "Ogród", "brama garażowa"))
        assertTrue(CostCatalog.matches("windows_doors_gate", "Stolarka", "brama garazowa"))
        assertFalse(CostCatalog.matches("windows_doors_gate", "Stolarka", "brama wjazdowa"))
        assertFalse(CostCatalog.matches("water_sewage", "Woda i kanalizacja", "woda na budowie"))
    }

    @Test fun comparisonFoldsSpacingAndSpellingWhileStoredLabelsAndKeysStayIntact() {
        val custom = CostCategory.Custom("custom-1", "Płyty  łazienkowe")
        assertEquals(CostCatalog.fold("  PLYTY\u00a0\u202fLAZIENKOWE  "), CostCatalog.fold(custom.label))
        assertTrue(CostCatalog.matches(custom.key, custom.label, "laz ply"))
        assertFalse(CostCatalog.matches(custom.key, custom.label, "pompa"))
        assertSame(custom, CostCatalog.resolve("custom-1", listOf(custom)))
        assertEquals("Płyty  łazienkowe", custom.label)
        for (c in CostCatalog.BUILT_IN) {
            assertEquals(c.defaultStage, CostCatalog.suggestedStage(c.key, ""))
            assertTrue(CostCatalog.matches(c.key, c.key, " "))
        }
    }

    @Test fun disambiguateProjectPermitsAndLandWithoutTreatingEveryMentionOfPlotAsPurchase() {
        val key = "formalities_design"
        assertEquals(Stage.PERMITS, CostCatalog.suggestedStage(key, "Opłata za pozwolenie na budowę"))
        assertEquals(Stage.PERMITS, CostCatalog.suggestedStage(key, "ZGLOSZENIE robót"))
        assertEquals(Stage.PLOT_PURCHASE, CostCatalog.suggestedStage(key, "Zaliczka na zakup działki nr 2"))
        assertEquals(Stage.PLOT_PURCHASE, CostCatalog.suggestedStage("site_garden", "Kupno gruntu"))
        assertEquals(Stage.DESIGN, CostCatalog.suggestedStage(key, "Zakup projektu zagospodarowania działki"))
        assertEquals(Stage.DESIGN, CostCatalog.suggestedStage(key, "Adaptacja projektu do pozwolenia"))
        assertEquals(Stage.GARDEN, CostCatalog.suggestedStage("site_garden", "Ogrodzenie działki"))
        assertEquals(Stage.GARDEN, CostCatalog.suggestedStage("site_garden", "Humus do ogrodu"))
        assertEquals(Stage.SITE_PREPARATION, CostCatalog.suggestedStage("groundworks_foundations", "Zdjęcie humusu"))
        assertEquals(Stage.FOUNDATIONS, CostCatalog.suggestedStage("groundworks_foundations", "Beton na ławy"))
        assertNull(CostCatalog.suggestedStage("transport", "Transport pustaków"))
        assertNull(CostCatalog.suggestedStage("custom-1", "Pozwolenie"))
    }

    @Test fun defaultExpenseTypeIsSuggestedOnlyForKnownCategories() {
        assertEquals(CostType.FORMALITIES, CostCatalog.suggestedType("formalities_design"))
        assertEquals(CostType.SERVICE, CostCatalog.suggestedType("formalities_design", "Adaptacja projektu"))
        assertEquals(CostType.FORMALITIES, CostCatalog.suggestedType("formalities_design", "Opłata skarbowa"))
        assertEquals(CostType.OTHER, CostCatalog.suggestedType("site_garden", "Zakup działki"))
        assertEquals(CostType.SERVICE, CostCatalog.suggestedType("site_utilities"))
        assertEquals(CostType.TRANSPORT, CostCatalog.suggestedType("transport"))
        assertNull(CostCatalog.suggestedType("equipment_tools"))
        assertNull(CostCatalog.suggestedType("custom-1"))
        assertNull(CostCatalog.suggestedType(null))
    }
}
