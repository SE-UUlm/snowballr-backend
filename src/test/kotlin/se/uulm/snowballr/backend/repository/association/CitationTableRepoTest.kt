package se.uulm.snowballr.backend.repository.association

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryTest
import se.uulm.snowballr.backend.table.PaperTable
import se.uulm.snowballr.backend.table.ProjectTable
import se.uulm.snowballr.backend.table.association.CitationTable
import se.uulm.snowballr.backend.table.association.ProjectPaperTable
import java.util.UUID

class CitationTableRepoTest : RepositoryTest(
    arrayOf(PaperTable, CitationTable, ProjectTable, ProjectPaperTable),
    true,
) {
    private val repo = CitationTableRepo(db)

    private suspend fun addCitation(paperId: UUID, referencedPaperId: UUID) = db.query {
        CitationTable.insert {
            it[CitationTable.paperId] = paperId
            it[CitationTable.citedPaperId] = referencedPaperId
        }
    }

    @Nested
    inner class GetBackwardReferencedPaperIdsOfPaperById {
        @Test
        fun `When a paper has no backward references, then none are returned`() = runTest {
            val paperId = insertPaperAndGetId()

            val backwardReferencedPaperIds = repo.getBackwardReferencedPaperIdsOfPaperById(paperId)

            assertThat(backwardReferencedPaperIds).isEmpty()
        }

        @Test
        fun `When a paper has one backward reference, then it is returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            addCitation(paperId, paperId2)

            val actualReferences = repo.getBackwardReferencedPaperIdsOfPaperById(paperId)

            assertThat(actualReferences).hasSize(1)
            assertThat(actualReferences).containsExactlyInAnyOrder(paperId2)
        }

        @Test
        fun `When a paper has two backward references, then they are returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            val paperId3 = insertPaperAndGetId()
            addCitation(paperId, paperId2)
            addCitation(paperId, paperId3)

            val actualReferences = repo.getBackwardReferencedPaperIdsOfPaperById(paperId)

            assertThat(actualReferences).hasSize(2)
            assertThat(actualReferences).containsExactlyInAnyOrder(paperId2, paperId3)
        }
    }

    @Nested
    inner class GetBackwardsReferencedPaperIdsOfProjectPapers {
        @Test
        fun `When no project paper has backward references, then an empty map is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            insertProjectPaperAndGetId(paperId = insertPaperAndGetId(), projectId = projectId, createdBy = testUserId)

            val references = repo.getBackwardsReferencedPaperIdsOfProjectPapers(projectId)

            assertThat(references).isEmpty()
        }

        @Test
        fun `When project papers have backward references, then they are returned keyed by the citing paper`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperWithoutReferencesId = insertPaperAndGetId()
                val citedPaperId1 = insertPaperAndGetId()
                val citedPaperId2 = insertPaperAndGetId()
                for (paperId in listOf(paperId1, paperId2, paperWithoutReferencesId)) {
                    insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                }
                addCitation(paperId1, citedPaperId1)
                addCitation(paperId1, citedPaperId2)
                addCitation(paperId2, citedPaperId2)

                val references = repo.getBackwardsReferencedPaperIdsOfProjectPapers(projectId)

                assertThat(references.keys).containsExactlyInAnyOrder(paperId1, paperId2)
                assertThat(references.getValue(paperId1)).containsExactlyInAnyOrder(citedPaperId1, citedPaperId2)
                assertThat(references.getValue(paperId2)).containsExactly(citedPaperId2)
            }

        @Test
        fun `When papers outside the project have backward references, then they are not returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val otherProjectId = insertProjectAndGetId(createdBy = testUserId)
            val projectPaperId = insertPaperAndGetId()
            val otherProjectPaperId = insertPaperAndGetId()
            val paperInNoProjectId = insertPaperAndGetId()
            val citedPaperId = insertPaperAndGetId()
            insertProjectPaperAndGetId(paperId = projectPaperId, projectId = projectId, createdBy = testUserId)
            insertProjectPaperAndGetId(
                paperId = otherProjectPaperId,
                projectId = otherProjectId,
                createdBy = testUserId,
            )
            addCitation(projectPaperId, citedPaperId)
            addCitation(otherProjectPaperId, citedPaperId)
            addCitation(paperInNoProjectId, citedPaperId)

            val references = repo.getBackwardsReferencedPaperIdsOfProjectPapers(projectId)

            assertThat(references).containsOnlyKeys(projectPaperId)
            assertThat(references.getValue(projectPaperId)).containsExactly(citedPaperId)
        }
    }

    @Nested
    inner class GetForwardReferencedPaperIdsOfPaperById {
        @Test
        fun `When a paper has no forward references, then none are returned`() = runTest {
            val paperId = insertPaperAndGetId()

            val forwardReferencedPaperIds = repo.getForwardReferencedPaperIdsOfPaperById(paperId)

            assertThat(forwardReferencedPaperIds).isEmpty()
        }

        @Test
        fun `When a paper has one forward reference, then it is returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val citedPaperId = insertPaperAndGetId()
            addCitation(paperId, citedPaperId)

            val actualReferences = repo.getForwardReferencedPaperIdsOfPaperById(citedPaperId)

            assertThat(actualReferences).hasSize(1)
            assertThat(actualReferences).containsExactlyInAnyOrder(paperId)
        }

        @Test
        fun `When a paper has two forward references, then they are returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            val citedPaperId = insertPaperAndGetId()
            addCitation(paperId, citedPaperId)
            addCitation(paperId2, citedPaperId)

            val actualReferences = repo.getForwardReferencedPaperIdsOfPaperById(citedPaperId)

            assertThat(actualReferences).hasSize(2)
            assertThat(actualReferences).containsExactlyInAnyOrder(paperId, paperId2)
        }
    }

    @Nested
    inner class AddBackwardReferencedPapers {
        @Test
        fun `When adding backward references, then they appear in the backward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            val added = repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertEquals(2, added)
            val actualReferences = repo.getBackwardReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactlyInAnyOrder(referencedPaperId1, referencedPaperId2)
        }

        @Test
        fun `When adding the same backward references twice, then no SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            val added1 = repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertEquals(2, added1)
            val added2 = assertDoesNotThrow {
                repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))
            }
            assertEquals(0, added2)
        }
    }

    @Nested
    inner class AddForwardReferencedPapers {
        @Test
        fun `When adding forward references, then they appear in the forward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            val added = repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertEquals(2, added)
            val actualReferences = repo.getForwardReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactlyInAnyOrder(referencedPaperId1, referencedPaperId2)
        }

        @Test
        fun `When adding the same forward references twice, then no SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            val added1 = repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertEquals(2, added1)
            val added2 = assertDoesNotThrow {
                repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))
            }
            assertEquals(0, added2)
        }
    }
}
