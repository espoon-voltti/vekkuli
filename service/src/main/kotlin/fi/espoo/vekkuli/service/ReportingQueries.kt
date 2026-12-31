package fi.espoo.vekkuli.service

import fi.espoo.vekkuli.boatSpace.terminateReservation.ReservationTerminationReason
import fi.espoo.vekkuli.domain.BoatSpaceAmenity
import fi.espoo.vekkuli.domain.BoatSpaceType
import fi.espoo.vekkuli.domain.BoatType
import fi.espoo.vekkuli.domain.CreationType
import fi.espoo.vekkuli.domain.OwnershipStatus
import fi.espoo.vekkuli.domain.PaymentType
import fi.espoo.vekkuli.domain.ReservationStatus
import fi.espoo.vekkuli.domain.ReservationValidity
import fi.espoo.vekkuli.domain.ReservationWarning
import org.jdbi.v3.core.Jdbi
import org.jdbi.v3.core.kotlin.inTransactionUnchecked
import org.jdbi.v3.core.kotlin.mapTo
import org.jdbi.v3.core.kotlin.withHandleUnchecked
import java.time.LocalDate
import java.time.LocalDateTime

data class StickerReportRow(
    val name: String?,
    val streetAddress: String?,
    val postalCode: String?,
    val postOffice: String?,
    val harbor: String?,
    val place: String?,
    val placeType: BoatSpaceType?,
    val amenity: BoatSpaceAmenity?,
    val boatName: String?,
    val boatType: BoatType?,
    val placeWidthCm: String?,
    val placeLengthCm: String?,
    val boatWidthCm: String?,
    val boatLengthCm: String?,
    val boatWeightKg: String?,
    val registrationCode: String?,
    val otherIdentification: String?,
    val ownership: OwnershipStatus?,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val productCode: String?,
    val totalCents: String?,
    val paid: LocalDateTime?,
    val creationType: CreationType?,
    val email: String?,
    val phone: String?,
    val boatInfo: String?,
    val trailerRegistrationCode: String?,
    val trailerWidthCm: String?,
    val trailerLengthCm: String?
)

fun getStickerReportRows(
    jdbi: Jdbi,
    reportingDate: LocalDate,
    today: LocalDate
): List<StickerReportRow> =
    jdbi.inTransactionUnchecked { tx ->
        tx
            .createQuery(
                """
                WITH active_reservations_today AS (
                        SELECT bsr.*
                        FROM boat_space_reservation bsr
                          LEFT JOIN boat_space_reservation bsr2 ON 
                            bsr2.original_reservation_id = bsr.id 
                            AND bsr2.status IN ('Confirmed', 'Invoiced') 
                            AND bsr2.creation_type IN ('Renewal','Switch')
                        WHERE
                            bsr2.id IS NULL AND
                            (bsr.start_date is NULL OR
                            (:today::date >= bsr.start_date
                            AND :today::date <= bsr.end_date))
                    )     
                SELECT
                    r.name, r.street_address, r.postal_code, r.post_office,
                    l.name AS harbor, CONCAT(bs.section, ' ', TO_CHAR(bs.place_number, 'FM000')) as place,
                    bs.type AS place_type, bs.amenity, b.name AS boat_name, b.type AS boat_type,
                    bs.width_cm AS place_width_cm, bs.length_cm AS place_length_cm, b.width_cm AS boat_width_cm, b.length_cm AS boat_length_cm, b.weight_kg AS boat_weight_kg, b.registration_code, b.other_identification,
                    b.ownership, bsr.start_date, bsr.end_date,
                    price.name AS product_code,
                    p.total_cents,
                    p.paid,
                    bsr.creation_type,
                    bsr.created,
                    r.email,
                    r.phone,
                    TRIM(COALESCE(other_identification || ' ', '') || COALESCE(extra_information, '')) AS boat_info,                    
                    COALESCE(t.registration_code, '') AS trailer_registration_code,
                    t.width_cm AS trailer_width_cm,
                    t.length_cm AS trailer_length_cm
                FROM active_reservations_today bsr
                    JOIN reserver r ON r.id = bsr.reserver_id
                    JOIN boat_space bs ON bs.id = bsr.boat_space_id
                    JOIN location l ON l.id = bs.location_id
                    JOIN payment p ON p.reservation_id = bsr.id AND p.status = 'Success'
                    LEFT JOIN boat b ON b.id = bsr.boat_id
                    LEFT JOIN current_price price ON price.id = bs.price_id
                    LEFT JOIN trailer t ON t.id = bsr.trailer_id
                WHERE
                    bsr.reserver_id IS NOT NULL
                    AND :reportingDate::date <= p.created::date
                """.trimIndent()
            ).bind("reportingDate", reportingDate)
            .bind("today", today)
            .mapTo<StickerReportRow>()
            .list()
    }

data class BillingReportRow(
    val reserverName: String,
    val creationType: CreationType?,
    val validity: ReservationValidity?,
    val placeType: BoatSpaceType?,
    val harbor: String?,
    val pier: String?,
    val placeNumber: Int?,
    val paid: LocalDateTime,
    val totalCents: Int,
    val paymentType: PaymentType,
    val productCode: String?,
    val reference: String?
)

fun getBillingReportRows(
    jdbi: Jdbi,
    startDate: LocalDate,
    endDate: LocalDate
): List<BillingReportRow> =
    jdbi.withHandleUnchecked { handle ->
        handle
            .createQuery(
                """
                SELECT
                    r.name AS reserver_name,
                    bsr.creation_type,
                    bsr.validity,
                    bs.type AS place_type,
                    l.name AS harbor,
                    bs.section AS pier,
                    bs.place_number,
                    p.paid,
                    p.total_cents,
                    p.payment_type,
                    price.name AS product_code,
                    COALESCE(i.reference, p.reference) AS reference
                FROM payment p
                    JOIN reserver r ON r.id = p.reserver_id
                    LEFT JOIN boat_space_reservation bsr ON bsr.id = p.reservation_id
                    LEFT JOIN boat_space bs ON bs.id = bsr.boat_space_id
                    LEFT JOIN location l ON l.id = bs.location_id
                    LEFT JOIN invoice i ON i.payment_id = p.id
                    LEFT JOIN price ON bs.price_id = price.id
                WHERE
                    p.status = 'Success'
                    AND p.paid::date BETWEEN :startDate AND :endDate
                """.trimIndent()
            ).bind("startDate", startDate)
            .bind("endDate", endDate)
            .mapTo<BillingReportRow>()
            .list()
    }

data class BoatSpaceReportRow(
    val reservationId: Int?,
    val boatSpaceId: Int,
    val harbor: String?,
    val pier: String?,
    val place: String?,
    val placeWidthCm: String?,
    val placeLengthCm: String?,
    val boatWidthCm: String?,
    val boatLengthCm: String?,
    val amenity: BoatSpaceAmenity?,
    val name: String?,
    val municipality: String?,
    val registrationCode: String?,
    val totalCents: String?,
    val productCode: String?,
    val terminationTimestamp: LocalDateTime?,
    val terminationReason: ReservationTerminationReason?,
    val startDate: LocalDate?,
    val endDate: LocalDate?,
    val paid: LocalDateTime?,
    val creationType: CreationType?,
    val boatSpaceType: BoatSpaceType?,
    val reservationStatus: ReservationStatus?,
    val email: String?,
    val phone: String?,
    val boatInfo: String?,
    val trailerRegistrationCode: String?,
    val trailerWidthCm: String?,
    val trailerLengthCm: String?,
    val active: Boolean = true,
    val inactiveReason: String? = null,
    val exceptionNotes: String? = null,
    val discountPercentage: Int? = null,
    val espooRulesApplied: Boolean? = null,
    val reservationNote: String? = null
)

data class BoatSpaceReportRowWithWarnings(
    val boatSpaceReportRow: BoatSpaceReportRow,
    val warnings: List<ReservationWarning>
)

fun getReservationWarningsByReservationId(jdbi: Jdbi): Map<Int, List<ReservationWarning>> =
    jdbi
        .withHandleUnchecked { handle ->
            handle
                .createQuery(
                    """
                    SELECT
                        id,
                        reservation_id,
                        boat_id,
                        trailer_id,
                        invoice_number,
                        key,
                        info_text
                    FROM reservation_warning
                    """.trimIndent()
                ).mapTo<ReservationWarning>()
                .list()
        }.groupBy { it.reservationId }

fun getWarningsBoatSpaceReportRows(
    jdbi: Jdbi,
    reportDate: LocalDateTime
): List<BoatSpaceReportRowWithWarnings> {
    val warningsByReservationId = getReservationWarningsByReservationId(jdbi)

    if (warningsByReservationId.isEmpty()) {
        return emptyList()
    }

    return getBoatSpaceReportRows(jdbi, reportDate, warningsByReservationId.keys.toList())
        .map { row ->
            BoatSpaceReportRowWithWarnings(
                boatSpaceReportRow = row,
                warnings = row.reservationId?.let { warningsByReservationId[it] }.orEmpty()
            )
        }
}

fun getBoatSpaceReportRows(
    jdbi: Jdbi,
    reportDate: LocalDateTime,
    ids: List<Int>? = null
): List<BoatSpaceReportRow> =
    jdbi.inTransactionUnchecked { tx ->
        val query =
            tx
                .createQuery(
                    """
                        
                    WITH active_reservations AS (
                        SELECT bsr.*
                        FROM boat_space_reservation bsr
                          LEFT JOIN boat_space_reservation bsr2 ON 
                            bsr2.original_reservation_id = bsr.id 
                            AND bsr2.status IN ('Confirmed', 'Invoiced') 
                            AND bsr2.creation_type IN ('Renewal','Switch')
                        WHERE
                            bsr2.id IS NULL AND
                            (bsr.start_date is NULL OR
                            (:reportDate::date >= bsr.start_date
                            AND :reportDate::date <= bsr.end_date))
                    ) 
                    SELECT
                        bsr.id AS reservation_id,
                        bs.id AS boat_space_id,
                        l.name AS harbor,
                        bs.section AS pier,
                        CONCAT(bs.section, ' ', TO_CHAR(bs.place_number, 'FM000')) AS place,
                        bs.width_cm AS place_width_cm, bs.length_cm AS place_length_cm,
                        b.width_cm AS boat_width_cm, b.length_cm AS boat_length_cm,
                        bs.amenity,
                        r.name,
                        coalesce(m.name, '') AS municipality,
                        b.registration_code,
                        p.total_cents,
                        price.name AS product_code,
                        bsr.termination_timestamp,
                        bsr.termination_reason,
                        bsr.start_date,
                        bsr.end_date,
                        p.paid,
                        bsr.creation_type,
                        bs.type AS boat_space_type,
                        bsr.status AS reservation_status,
                        r.email,
                        r.phone,
                        TRIM(COALESCE(other_identification || ' ', '') || COALESCE(extra_information, '')) AS boat_info,
                        COALESCE(t.registration_code, '') AS trailer_registration_code,
                        t.width_cm AS trailer_width_cm,
                        t.length_cm AS trailer_length_cm,
                        bs.is_active AS active,
                        bs.inactive_reason,
                        r.exception_notes,
                        r.discount_percentage,
                        r.espoo_rules_applied,
                        bsr.note AS reservation_note
                    FROM boat_space bs
                         LEFT JOIN location l ON l.id = bs.location_id
                         LEFT JOIN active_reservations bsr ON bsr.boat_space_id = bs.id
                         LEFT JOIN reserver r ON r.id = bsr.reserver_id
                         LEFT JOIN payment p ON p.reservation_id = bsr.id AND p.status = 'Success'
                         LEFT JOIN boat b ON b.id = bsr.boat_id
                         LEFT JOIN municipality m ON m.code = r.municipality_code
                         LEFT JOIN current_price price ON price.id = bs.price_id
                         LEFT JOIN trailer t ON t.id = bsr.trailer_id
                    ${if (!ids.isNullOrEmpty()) "WHERE bsr.id in (<ids>)" else ""}     
                    ORDER BY harbor, pier, place
                    """.trimIndent()
                ).bind("reportDate", reportDate)
        if (!ids.isNullOrEmpty()) {
            query.bindList("ids", ids)
        }

        query
            .mapTo<BoatSpaceReportRow>()
            .list()
    }

fun getFreeBoatSpaceReportRows(
    jdbi: Jdbi,
    reportDate: LocalDateTime,
    includeInactive: Boolean = false
): List<BoatSpaceReportRow> =
    jdbi.inTransactionUnchecked { tx ->
        val query =
            tx
                .createQuery(
                    """
WITH active_reservations AS (
    SELECT bsr.*
    FROM boat_space_reservation bsr
      LEFT JOIN boat_space_reservation bsr2 ON 
        bsr2.original_reservation_id = bsr.id 
        AND bsr2.status IN ('Confirmed', 'Invoiced') 
        AND bsr2.creation_type IN ('Renewal','Switch')
    WHERE
        bsr2.id IS NULL AND
        (bsr.start_date is NULL OR
        (:reportDate::date >= bsr.start_date
        AND :reportDate::date <= bsr.end_date))
), places_with_active_reservations AS (
    SELECT bs.id
    FROM boat_space bs
         JOIN active_reservations bsr ON bsr.boat_space_id = bs.id
    WHERE
    :reportDate::date >= bsr.start_date
    AND :reportDate::date <= bsr.end_date
    AND (bsr.status = 'Confirmed' OR bsr.status = 'Invoiced' OR bsr.status = 'Cancelled')
)
SELECT
    bs.id AS boat_space_id,
    l.name AS harbor,
    bs.section AS pier,
    CONCAT(bs.section, ' ', TO_CHAR(bs.place_number, 'FM000')) AS place,
    bs.width_cm AS place_width_cm, bs.length_cm AS place_length_cm,
    bs.amenity,
    bs.type AS boat_space_type,
    price.name AS product_code,
    bs.is_active AS active,
    bs.inactive_reason
FROM boat_space bs
    JOIN location l ON bs.location_id = l.id
    LEFT JOIN current_price price ON price.id = bs.price_id
WHERE
    (:includeInactive OR bs.is_active) AND
    NOT EXISTS (
        SELECT 1
        FROM places_with_active_reservations paw
        WHERE paw.id = bs.id
    )
ORDER BY harbor, pier, place
                    """.trimIndent()
                ).bind("reportDate", reportDate)
                .bind("includeInactive", includeInactive)

        query
            .mapTo<BoatSpaceReportRow>()
            .list()
    }
