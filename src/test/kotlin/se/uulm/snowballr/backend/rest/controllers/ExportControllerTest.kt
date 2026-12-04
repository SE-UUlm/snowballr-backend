package se.uulm.snowballr.backend.rest.controllers

import io.mockk.coEvery
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import se.uulm.snowballr.backend.context.RequestContext
import se.uulm.snowballr.backend.model.export.ExportFormat
import se.uulm.snowballr.backend.model.export.FileExport
import se.uulm.snowballr.backend.service.IExportService
import java.util.UUID

class ExportControllerTest {
    private val exportService = mockk<IExportService>()
    private val controller = ExportController(exportService)
    private var previousContext: RequestContext? = null

    @BeforeEach
    fun bindRequestContext() {
        previousContext = RequestContext.bind(RequestContext())
    }

    @AfterEach
    fun restoreRequestContext() {
        RequestContext.unbind(previousContext)
    }

    @Nested
    inner class ExportProject {
        @ParameterizedTest
        @ValueSource(strings = ["Study_2026-12-04.json", "Prüfungs-Studie_2026-12-04.json", "文献综述_2026-12-04.json"])
        fun `When a project is exported, then the Content-Disposition header is ASCII-only and carries the exact filename`(
            filename: String,
        ) {
            val projectId = UUID.randomUUID()
            coEvery { exportService.exportProject(projectId, ExportFormat.JSON) } returns
                FileExport(data = "{}".toByteArray(), filename = filename)

            val response = controller.exportProject(projectId, ExportFormat.JSON)

            // Tomcat writes header values as ISO-8859-1 and silently drops a header it cannot encode, so a raw
            // non-ASCII filename would either be sent as invalid bytes or lose the Content-Disposition entirely.
            val header = requireNotNull(response.headers.getFirst(HttpHeaders.CONTENT_DISPOSITION))
            assertTrue(header.all { it.code < 128 }, "Content-Disposition must be ASCII-only, but was: $header")

            val contentDisposition = ContentDisposition.parse(header)
            assertTrue(contentDisposition.isAttachment)
            assertEquals(filename, contentDisposition.filename)
        }
    }
}
