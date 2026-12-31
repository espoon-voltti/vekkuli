package fi.espoo.vekkuli.boatSpace.boatSpaceDetails

import fi.espoo.vekkuli.boatSpace.boatSpaceList.components.BoatSpaceRow
import fi.espoo.vekkuli.domain.ReservationStatus
import fi.espoo.vekkuli.domain.ReserverType
import fi.espoo.vekkuli.utils.addTestId
import fi.espoo.vekkuli.utils.formatAsFullDate
import fi.espoo.vekkuli.utils.formatAsFullDateTime
import fi.espoo.vekkuli.views.BaseView
import fi.espoo.vekkuli.views.common.CommonComponents
import org.springframework.stereotype.Service
import org.springframework.web.util.HtmlUtils.htmlEscape
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*

data class BoatSpaceHistory(
    val reservationId: Int,
    val note: String?,
    val reserverId: UUID?,
    val reserverType: ReserverType?,
    val reserverName: String?,
    val reserverPhoneNumber: String?,
    val reserverEmailAddress: String?,
    val reservationStatus: ReservationStatus,
    val reservationCreateDate: LocalDateTime,
    val reservationEndDate: LocalDate,
    val boatRegistrationNumber: String?,
    val boatName: String?,
)

@Service
class BoatSpaceDetails(
    private val boatSpaceRow: BoatSpaceRow,
    private val commonComponents: CommonComponents
) : BaseView() {
    fun render(
        boatSpaceId: Int,
        boatSpaceName: String,
        active: Boolean,
        inactiveReason: String?,
        boatSpaceReservationHistory: List<BoatSpaceHistory>,
        today: LocalDate
    ): String {
        fun getReserverDetailsUrl(reservation: BoatSpaceHistory) =
            boatSpaceRow.getReserverPage(reservation.reserverId, reservation.reserverType)

        fun reserverColumn(
            reservation: BoatSpaceHistory,
            index: Int
        ): String {
            if (reservation.reserverId != null) {
                return """<a ${addTestId(
                    "reserver-column-$index"
                )} href=${getReserverDetailsUrl(reservation)}>${reservation.reserverName}</a>"""
            }
            val note = reservation.note?.let { """<p class="information-text">${htmlEscape(it)}</p>""" } ?: ""
            return """<span ${addTestId("reserver-column-$index")}>${t("boatSpaceList.noReserver")}</span>$note"""
        }

        fun terminateButton(
            reservation: BoatSpaceHistory,
            index: Int
        ): String {
            val isActive = reservation.reservationStatus == ReservationStatus.Confirmed && !reservation.reservationEndDate.isBefore(today)
            if (reservation.reserverId != null || !isActive) return ""
            // language=HTML
            return """
                <form method="post" action="/virkailija/venepaikat/$boatSpaceId/varaukset/${reservation.reservationId}/paata"
                    onsubmit="return confirm('${htmlEscape(t("boatSpaceDetails.terminateNoReserver.confirm"))}')">
                    <button type="submit" class="button is-small is-danger is-outlined" ${addTestId("terminate-no-reserver-$index")}>
                        ${t("boatSpaceDetails.button.terminate")}
                    </button>
                </form>
                """.trimIndent()
        }

        fun historyRow(
            reservation: BoatSpaceHistory,
            index: Int
        ) = """
            <tr>
               <td>${reserverColumn(reservation, index)}</td>
               <td>${reservation.reserverPhoneNumber ?: '-'}</td>
               <td>${reservation.reserverEmailAddress ?: '-'}</td>
               <td>${reservation.boatRegistrationNumber ?: '-'}</td>
               <td>${reservation.boatName ?: '-'}</td>
               <td>${t("boatSpaceDetails.reservationStatus.${reservation.reservationStatus}")}</td>
               <td>${formatAsFullDateTime(reservation.reservationCreateDate)}</td>
               <td>${formatAsFullDate(reservation.reservationEndDate)}</td>
               <td>${terminateButton(reservation, index)}</td>
            </tr>
            """.trimIndent()

        val reservationHistoryRows =
            boatSpaceReservationHistory
                .mapIndexed { index, reservation -> historyRow(reservation, index) }
                .joinToString("")

        // language=HTML
        val inactiveSection =
            if (active) {
                ""
            } else {
                val title = t("boatSpaceDetails.inactive.title")
                """
                <div class='container block' ${addTestId("inactive-section")}>
                    <p class="is-flex is-align-items-center is-gap-1 mb-xl"><span id='status-ball' class='inactive'></span>$title</p>
                    ${inactiveReason?.let { "<p ${addTestId("inactive-reason")}>${htmlEscape(it)}</p>" } ?: ""}
                </div>
                """.trimIndent()
            }

        // language=HTML
        return """
            <div class='section' ${addTestId("boat-space-details-container")}>
                <div class='container block'>
                ${commonComponents.goBackButton("/virkailija/venepaikat/selaa")}
                   <h2>$boatSpaceName</h2>
                </div>
                $inactiveSection
                <div class='container block'>
                        <h3>${t("boatSpaceDetails.history.title")}</h3>
                        <div class='table-container'>
                            <table ${addTestId("reservation-history-table")} class='table is-hoverable'>
                                <thead>
                                    <tr>
                                        <th>${t("boatSpaceDetails.header.reserver")}</th>
                                        <th>${t("boatSpaceDetails.header.phoneNumber")}</th>
                                        <th>${t("boatSpaceDetails.header.email")}</th>
                                        <th>${t("boatSpaceDetails.header.registrationNumber")}</th>
                                        <th>${t("boatSpaceDetails.header.boatName")}</th>
                                        <th>${t("boatSpaceDetails.header.reservationStatus")}</th>
                                        <th>${t("boatSpaceDetails.header.reservationCreated")}</th>
                                        <th>${t("boatSpaceDetails.header.reservationValidUntil")}</th>
                                        <th></th>
                                    </tr>
                                </thead>
                                <tbody>
                                    $reservationHistoryRows
                                </tbody>
                            </table>
                        </div>
                </div>
            </div>
            """.trimIndent()
    }
}
