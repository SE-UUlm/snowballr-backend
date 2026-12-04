package se.uulm.snowballr.backend.rest.controllers

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import se.uulm.snowballr.backend.model.export.ExportFormat
import se.uulm.snowballr.backend.rest.REST_API_ENABLED_PROPERTY
import se.uulm.snowballr.backend.rest.onRequest
import se.uulm.snowballr.backend.service.IExportService
import java.nio.charset.StandardCharsets
import java.util.UUID

@RestController
@ConditionalOnBooleanProperty(REST_API_ENABLED_PROPERTY)
@RequestMapping(Routes.EXPORT_ROUTE)
class ExportController(private val exportService: IExportService) {
    @GetMapping("/formats")
    fun getAvailableExportFormats(): Set<ExportFormat> = onRequest { exportService.getAvailableExportFormats() }

    @GetMapping("/projects/{projectId}")
    fun exportProject(@PathVariable projectId: UUID, @RequestParam format: ExportFormat): ResponseEntity<ByteArray> =
        onRequest {
            val export = exportService.exportProject(projectId, format)

            ResponseEntity.ok()
                .contentType(format.mediaType)
                .header(
                    HttpHeaders.CONTENT_DISPOSITION,
                    ContentDisposition.attachment().filename(
                        export.filename,
                        StandardCharsets.UTF_8,
                    ).build().toString(),
                )
                .body(export.data)
        }
}

private val ExportFormat.mediaType: MediaType
    get() = when (this) {
        ExportFormat.JSON -> MediaType.APPLICATION_JSON
    }
