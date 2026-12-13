package se.uulm.snowballr.backend.rest.controllers

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.outgoing.paper.PaperResponse
import se.uulm.snowballr.backend.model.outgoing.readinglist.ReadingListStatusResponse
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IReadingListService
import java.util.UUID

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.READING_LIST_ROUTE)
class ReadingListController(private val readingListService: IReadingListService) {
    @GetMapping
    fun getReadingList(): List<PaperResponse> = onRequest { readingListService.getReadingList() }

    /**
     * A boolean body rather than `HEAD` with a status code: the service already answers 404 for an unknown paper,
     * which a 404 for "not on the list" could not be told apart from.
     */
    @GetMapping("/{paperId}")
    fun isPaperOnReadingList(@PathVariable paperId: UUID): ReadingListStatusResponse = onRequest {
        ReadingListStatusResponse(readingListService.isPaperOnReadingList(paperId))
    }

    @PutMapping("/{paperId}")
    fun addPaperToReadingList(@PathVariable paperId: UUID) {
        onRequest { readingListService.addPaperToReadingList(paperId) }
    }

    @DeleteMapping("/{paperId}")
    fun removePaperFromReadingList(@PathVariable paperId: UUID) {
        onRequest { readingListService.removePaperFromReadingList(paperId) }
    }
}
