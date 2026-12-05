package se.uulm.snowballr.backend.repository.association

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.insert
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryTest
import se.uulm.snowballr.backend.repository.isUniqueConstraintViolation
import se.uulm.snowballr.backend.table.PaperTable
import se.uulm.snowballr.backend.table.association.CitationTable
import java.sql.SQLException
import java.util.UUID

class CitationTableRepoTest : RepositoryTest(arrayOf(PaperTable, CitationTable), false) {
    private val repo = CitationTableRepo(db)

    private suspend fun addCitation(paperId: UUID, referencedPaperId: UUID) = db.query {
        CitationTable.insert {
            it[CitationTable.paperId] = paperId
            it[CitationTable.citedPaperId] = referencedPaperId
        }
    }

    @Nested
    inner class GetBackwardsReferencedPaperIdsOfPaperById {
        @Test
        fun `When a paper has no backward references, then none are returned`() = runTest {
            val paperId = insertPaperAndGetId()

            val backwardReferencedPaperIds = repo.getBackwardsReferencedPaperIdsOfPaperById(paperId)

            assertThat(backwardReferencedPaperIds).isEmpty()
        }

        @Test
        fun `When a paper has one backward reference, then it is returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            addCitation(paperId, paperId2)

            val actualReferences = repo.getBackwardsReferencedPaperIdsOfPaperById(paperId)

            assertThat(actualReferences).hasSize(1)
            assertThat(actualReferences).containsExactly(paperId2)
        }

        @Test
        fun `When a paper has two backward references, then they are returned`() = runTest {
            val paperId = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            val paperId3 = insertPaperAndGetId()
            addCitation(paperId, paperId2)
            addCitation(paperId, paperId3)

            val actualReferences = repo.getBackwardsReferencedPaperIdsOfPaperById(paperId)

            assertThat(actualReferences).hasSize(2)
            assertThat(actualReferences).containsExactlyInAnyOrder(paperId2, paperId3)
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
            assertThat(actualReferences).containsExactly(paperId)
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
    inner class AddBackwardReferencedPaper {
        @Test
        fun `When adding a backward reference, then it appears in the backward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId = insertPaperAndGetId()

            repo.addBackwardReferencedPaper(paperId, referencedPaperId)

            val actualReferences = repo.getBackwardsReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactly(referencedPaperId)
        }

        @Test
        fun `When adding the same backward reference twice, then an SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId = insertPaperAndGetId()

            repo.addBackwardReferencedPaper(paperId, referencedPaperId)

            val ex = assertThrows<SQLException> { repo.addBackwardReferencedPaper(paperId, referencedPaperId) }
            assertTrue(ex.isUniqueConstraintViolation())
        }
    }

    @Nested
    inner class AddBackwardReferencedPapers {
        @Test
        fun `When adding backward references, then they appear in the backward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            val actualReferences = repo.getBackwardsReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactly(referencedPaperId1, referencedPaperId2)
        }

        @Test
        fun `When adding the same backward references twice, then no SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertDoesNotThrow {
                repo.addBackwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))
            }
        }
    }

    @Nested
    inner class AddForwardReferencedPaper {
        @Test
        fun `When adding a forward reference, then it appears in the forward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val citingPaperId = insertPaperAndGetId()

            repo.addForwardReferencedPaper(paperId, citingPaperId)

            val actualReferences = repo.getForwardReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactly(citingPaperId)
        }

        @Test
        fun `When adding the same forward reference twice, then an SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val citingPaperId = insertPaperAndGetId()

            repo.addForwardReferencedPaper(paperId, citingPaperId)

            val ex = assertThrows<SQLException> { repo.addForwardReferencedPaper(paperId, citingPaperId) }
            assertTrue(ex.isUniqueConstraintViolation())
        }
    }

    @Nested
    inner class AddForwardReferencedPapers {
        @Test
        fun `When adding forward references, then they appear in the forward references`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            val actualReferences = repo.getForwardReferencedPaperIdsOfPaperById(paperId)
            assertThat(actualReferences).containsExactly(referencedPaperId1, referencedPaperId2)
        }

        @Test
        fun `When adding the same forward references twice, then no SQLException is thrown`() = runTest {
            val paperId = insertPaperAndGetId()
            val referencedPaperId1 = insertPaperAndGetId()
            val referencedPaperId2 = insertPaperAndGetId()

            repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))

            assertDoesNotThrow {
                repo.addForwardReferencedPapers(paperId, listOf(referencedPaperId1, referencedPaperId2))
            }
        }
    }
}
