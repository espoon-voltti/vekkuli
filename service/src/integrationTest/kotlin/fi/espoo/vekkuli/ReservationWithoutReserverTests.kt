package fi.espoo.vekkuli

import fi.espoo.vekkuli.boatSpace.boatSpaceList.BoatSpaceListParams
import fi.espoo.vekkuli.boatSpace.reservationForm.NoReserverReservationInput
import fi.espoo.vekkuli.boatSpace.reservationForm.ReservationFormService
import fi.espoo.vekkuli.boatSpace.terminateReservation.ReservationTerminationReason
import fi.espoo.vekkuli.boatSpace.terminateReservation.TerminateReservationService
import fi.espoo.vekkuli.common.BadRequest
import fi.espoo.vekkuli.domain.ReservationStatus
import fi.espoo.vekkuli.domain.ReservationValidity
import fi.espoo.vekkuli.domain.StorageType
import fi.espoo.vekkuli.service.BoatSpaceRepository
import fi.espoo.vekkuli.service.BoatSpaceService
import fi.espoo.vekkuli.service.boatSpaceReportToCsv
import fi.espoo.vekkuli.service.getAllBoatSpacesReport
import org.jdbi.v3.core.kotlin.withHandleUnchecked
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.junit.jupiter.SpringExtension

@ExtendWith(SpringExtension::class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ReservationWithoutReserverTests : IntegrationTestBase() {
    @Autowired
    lateinit var reservationFormService: ReservationFormService

    @Autowired
    lateinit var boatSpaceService: BoatSpaceService

    @Autowired
    lateinit var boatSpaceRepository: BoatSpaceRepository

    @Autowired
    lateinit var terminateReservationService: TerminateReservationService

    @BeforeEach
    override fun resetDatabase() {
        deleteAllReservations(jdbi)
    }

    private fun reserveWithoutReserver(
        boatSpaceId: Int,
        input: NoReserverReservationInput = NoReserverReservationInput(note = "Kaupungin oma käyttö")
    ) = reservationFormService.reserveSpaceWithoutReserverForEmployee(
        reservationFormService.getOrCreateReservationIdForEmployee(userId, boatSpaceId),
        userId,
        input
    )

    private fun reservationColumn(
        column: String,
        reservationId: Int
    ): String? =
        jdbi.withHandleUnchecked { handle ->
            handle
                .createQuery("SELECT $column::text FROM boat_space_reservation WHERE id = :id")
                .bind("id", reservationId)
                .mapTo(String::class.java)
                .one()
        }

    private fun countRows(
        table: String,
        reservationId: Int
    ): Int =
        jdbi.withHandleUnchecked { handle ->
            handle
                .createQuery("SELECT count(*) FROM $table WHERE reservation_id = :id")
                .bind("id", reservationId)
                .mapTo(Int::class.java)
                .one()
        }

    @Test
    fun `employee can reserve a place without a reserver`() {
        val reservation =
            reserveWithoutReserver(
                boatSpaceIdForSlip,
                NoReserverReservationInput(ReservationValidity.FixedTerm, note = "  Kaupungin oma käyttö  ")
            )

        assertEquals(ReservationStatus.Confirmed, reservation.status)
        assertNull(reservation.reserverId)
        assertNull(reservationColumn("boat_id", reservation.id))
        assertEquals(timeProvider.getCurrentDate(), reservation.startDate)
        assertEquals(0, countRows("payment", reservation.id), "No payment is created")
        assertEquals(0, countRows("invoice", reservation.id), "No invoice is created")
        assertEquals("Kaupungin oma käyttö", reservationColumn("note", reservation.id))
    }

    @Test
    fun `a reservation without a reserver needs a note`() {
        assertThrows<BadRequest> { reserveWithoutReserver(boatSpaceIdForSlip, NoReserverReservationInput(note = " ")) }
    }

    @Test
    fun `a winter place reserved without a reserver needs a storage type`() {
        assertThrows<BadRequest> { reserveWithoutReserver(boatSpaceIdForWinter, NoReserverReservationInput(note = "Talvikäyttö")) }

        // The employee's unfinished reservation is reused, so the retry confirms the same reservation
        val winterReservation =
            reserveWithoutReserver(
                boatSpaceIdForWinter,
                NoReserverReservationInput(storageType = StorageType.Buck, note = "Talvikäyttö")
            )
        assertEquals(StorageType.Buck.name, reservationColumn("storage_type", winterReservation.id))
    }

    @Test
    fun `place reserved without a reserver is taken in the boat space list and for citizens`() {
        reserveWithoutReserver(boatSpaceIdForSlip)

        val freeSpaces = boatSpaceService.getBoatSpacesFiltered(BoatSpaceListParams(showOnlyFreeSpaces = true)).items
        assertTrue(freeSpaces.none { it.id == boatSpaceIdForSlip }, "Place is not listed as free")

        val row = boatSpaceService.getBoatSpacesFiltered(BoatSpaceListParams()).items.first { it.id == boatSpaceIdForSlip }
        assertNull(row.reserverId)
        assertEquals("Kaupungin oma käyttö", row.reservationNote)

        assertFalse(boatSpaceRepository.isBoatSpaceAvailable(boatSpaceIdForSlip, citizenIdLeo), "Citizens can't reserve the place")
    }

    @Test
    fun `reservation without a reserver is shown in the boat space history and can be ended`() {
        val reservation = reserveWithoutReserver(boatSpaceIdForSlip)

        val historyRow = boatSpaceService.getBoatSpaceHistory(boatSpaceIdForSlip).single { it.reservationId == reservation.id }
        assertNull(historyRow.reserverId)
        assertEquals("Kaupungin oma käyttö", historyRow.note)

        terminateReservationService.terminateBoatSpaceReservationAsEmployee(
            reservation.id,
            userId,
            ReservationTerminationReason.Other,
            timeProvider.getCurrentDate(),
            messageTitle = "",
            messageContent = "",
            sendTerminationNoticeToCitizen = false
        )
        val ended = boatSpaceService.getBoatSpaceHistory(boatSpaceIdForSlip).single { it.reservationId == reservation.id }
        assertEquals(ReservationStatus.Cancelled, ended.reservationStatus)
        assertEquals(timeProvider.getCurrentDate(), ended.reservationEndDate)
    }

    @Test
    fun `boat place report shows the note as the reserver`() {
        reserveWithoutReserver(boatSpaceIdForSlip)

        val csv = boatSpaceReportToCsv(getAllBoatSpacesReport(jdbi, timeProvider.getCurrentDateTime()), emptyMap())
        assertTrue(csv.contains("Ei varaajaa: Kaupungin oma käyttö"))
    }
}
