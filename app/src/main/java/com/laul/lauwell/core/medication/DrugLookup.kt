package com.laul.lauwell.core.medication

// The add flow's Health Canada search (decision "Health Canada drug lookup", 2026-12-10): our API's POST /drugs/search
// on our copy of the Drug Product Database (backend/api/drugs.js). Drugs only; supplements are typed.

/**
 * One result: the marketed products of one [brand] sharing [ingredients], [strength], [dosageForm] and [route]
 * ("Pantoprazole", "40 mg", "Tablet, delayed release", "oral", "Pantoloc"), [products] of them, nearly always one.
 * [form] is one of the add flow's 12 forms (a `MedicationForm` key); [dosageForm] is Health Canada's wording, shown in
 * the results only. [din] only when the result is a single product.
 */
data class DrugMatch(
    val ingredients: String,
    val strength: String,
    val dosageForm: String,
    val form: String,
    val route: String,
    val atcCode: String?,
    val din: String?,
    val products: Int,
    val brand: String? = null,
)

interface DrugLookup {
    /**
     * The results for [query] (at least 3 letters, or none), at most 50, the likeliest first. Throws an IOException
     * when the API can't be reached or answers an error.
     */
    suspend fun search(query: String): List<DrugMatch>
}
