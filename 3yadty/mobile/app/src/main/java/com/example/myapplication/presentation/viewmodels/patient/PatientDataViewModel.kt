package com.example.myapplication.presentation.viewmodels.patient

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.myapplication.data.repository.PatientRepositories
import com.example.myapplication.data.repository.SupabasePatientStore
import com.example.myapplication.domain.repository.*

class PatientDataViewModel(
    private val clinics: ClinicRepository = PatientRepositories.clinics,
    private val bookings: BookingRepository = PatientRepositories.bookings,
    private val favorites: FavoritesRepository = PatientRepositories.favorites,
    private val reviews: ReviewsRepository = PatientRepositories.reviews,
    private val profile: ProfileRepository = PatientRepositories.profile,
    private val refreshAllData: suspend () -> Unit = SupabasePatientStore::refreshAll
) : ViewModel() {
    val clinicItems get() = clinics.items
    val bookingItems get() = bookings.items
    val name get() = profile.name
    val phone get() = profile.phone
    val email get() = profile.email
    fun isFavorite(id: Int) = favorites.contains(id)
    fun hasReview(reference: String) = reviews.hasReview(reference)
    fun clinicReviews(id: Int) = reviews.forClinic(id)
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var reviewError by mutableStateOf<String?>(null)
        private set

    init { action { refreshAllData() } }

    private fun action(block: suspend () -> Unit) {
        if (loading) return
        loading = true
        error = null
        viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "تعذر تنفيذ العملية. حاول مرة أخرى." }
            finally { loading = false }
        }
    }

    fun refresh() = action { refreshAllData() }
    fun toggleFavorite(id: Int) = action { favorites.toggle(id) }
    fun removeFavorite(id: Int) = action { favorites.remove(id) }
    fun cancelBooking(reference: String, reason: String? = null) = action { bookings.cancel(reference, reason) }
    fun submitReview(reference: String, rating: Int, comment: String) {
        if (loading) return
        loading = true
        reviewError = null
        viewModelScope.launch {
            try {
                if (!reviews.add(reference, rating, comment)) {
                    reviewError = "تعذر حفظ التقييم. تحقق من الحجز وصلاحيات الحساب."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reviewError = e.message ?: "تعذر حفظ التقييم حالياً. حاول مرة أخرى."
            } finally {
                loading = false
            }
        }
    }
}
