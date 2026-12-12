package se.uulm.snowballr.backend.repository.association

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import se.uulm.snowballr.backend.model.PaperNavigationDirection
import se.uulm.snowballr.backend.model.dto.projectpaper.PaperDecision
import se.uulm.snowballr.backend.model.exception.FailedPreconditionException
import se.uulm.snowballr.backend.model.exception.NotFoundException
import se.uulm.snowballr.backend.model.exception.notfound.entity.ProjectPaperNotFoundException
import se.uulm.snowballr.backend.repository.PaperTableRepo
import se.uulm.snowballr.backend.repository.ProjectTableRepo
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertExternalId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectAndGetId
import se.uulm.snowballr.backend.repository.RepositoryHelper.insertProjectPaperAndGetId
import se.uulm.snowballr.backend.repository.RepositoryTest
import se.uulm.snowballr.backend.repository.isUniqueConstraintViolation
import se.uulm.snowballr.backend.table.PaperTable
import se.uulm.snowballr.backend.table.ProjectTable
import se.uulm.snowballr.backend.table.association.PaperHasExternalIdTable
import se.uulm.snowballr.backend.table.association.ProjectPaperTable
import se.uulm.snowballr.backend.utils.assertResultFailure
import se.uulm.snowballr.backend.utils.assertResultSuccess
import java.sql.SQLException
import java.util.UUID
import kotlin.random.Random

class ProjectPaperTableRepoTest :
    RepositoryTest(arrayOf(ProjectPaperTable, ProjectTable, PaperTable, PaperHasExternalIdTable), true) {
    private val repo = ProjectPaperTableRepo(db)
    private val paperRepo = PaperTableRepo(db)
    private val projectRepo = ProjectTableRepo(db)

    @Nested
    inner class GetProjectPaper {
        @Test
        fun `When a project paper is found, then a successful result with the correct project paper is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId,
                    projectId = projectId,
                    localPaperId = 0,
                    createdBy = testUserId,
                )

                val result = repo.getProjectPaper(projectId, paperId)

                val projectPaper = assertResultSuccess(result)
                assertEquals(projectId, projectPaper.projectId)
                assertEquals(paperId, projectPaper.paperId)
                assertEquals(0, projectPaper.localPaperId)
                assertEquals(0, projectPaper.stage)
                assertEquals(PaperDecision.ACCEPTED, projectPaper.decision)
                assertEquals(testUserId, projectPaper.createdBy)
            }

        @Test
        fun `When a project paper is not found, then a failed result with a NotFoundException is returned`() = runTest {
            val result = repo.getProjectPaper(UUID.randomUUID(), UUID.randomUUID())

            assertResultFailure<NotFoundException>(result)
        }
    }

    @Nested
    inner class GetProjectPaperByRelativeId {
        @Test
        fun `When no project with the given id exists, then a failed result with a ProjectPaperNotFoundException is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val projectPaper = repo.getProjectPaper(projectId, paperId).getOrThrow()

                val result = repo.getProjectPaperByRelativeId(UUID.randomUUID(), projectPaper.localPaperId)

                assertResultFailure<ProjectPaperNotFoundException>(result)
            }

        @Test
        fun `When no project paper with the given local id exists in the project, then a failed result with a ProjectPaperNotFoundException is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)

                val result = repo.getProjectPaperByRelativeId(projectId, Random.nextInt())

                assertResultFailure<ProjectPaperNotFoundException>(result)
            }

        @Test
        fun `When a project paper with the given local id in the project is found, then a successful result with the correct project paper is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                val projectPaperId =
                    insertProjectPaperAndGetId(
                        paperId = paperId,
                        projectId = projectId,
                        localPaperId = 0,
                        createdBy = testUserId,
                    )
                var projectPaper = repo.getProjectPaper(projectId, paperId).getOrThrow()
                val result = repo.getProjectPaperByRelativeId(projectId, projectPaper.localPaperId)

                projectPaper = assertResultSuccess(result)
                assertEquals(projectPaperId, projectPaper.id)
                assertEquals(projectId, projectPaper.projectId)
                assertEquals(paperId, projectPaper.paperId)
                assertEquals(0, projectPaper.localPaperId)
                assertEquals(0, projectPaper.stage)
                assertEquals(PaperDecision.ACCEPTED, projectPaper.decision)
                assertEquals(testUserId, projectPaper.createdBy)
            }
    }

    @Nested
    inner class DoesProjectPaperExistsByPaperId {
        @Test
        fun `When a project paper exists that is associated with the given paper ID in the project identified by the given project ID, then true is returned`() =
            runTest {
                val projectId =
                    insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)
                val isProjectPaperExistent = repo.doesProjectPaperExist(projectId, paperId)

                assertTrue(isProjectPaperExistent)
            }

        @Test
        fun `When no project paper exists that is associated with the given paper ID in the project identified by the given project ID, then false is returned`() =
            runTest {
                val projectId = UUID.randomUUID()
                val paperId = UUID.randomUUID()
                val isProjectExistent = repo.doesProjectPaperExist(projectId, paperId)

                assertFalse(isProjectExistent)
            }
    }

    @Nested
    inner class GetAllProjectPapersForProject {
        @Test
        fun `When no project with the given ID exists, then an empty list is returned`() = runTest {
            val projectId = UUID.randomUUID()

            val result = repo.getAllProjectPapersForProject(projectId)

            assertThat(result).isEmpty()
        }

        @Test
        fun `When the project exists and has no project papers, then an empty list is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val anotherProject = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            insertProjectPaperAndGetId(paperId = paperId, projectId = anotherProject, createdBy = testUserId)

            val result = repo.getAllProjectPapersForProject(projectId)

            assertThat(result).isEmpty()
        }

        @Test
        fun `When a project with project papers exists, then all project papers are returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId1 = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            val projectPaperId1 =
                insertProjectPaperAndGetId(paperId = paperId1, projectId = projectId, createdBy = testUserId)
            val projectPaperId2 =
                insertProjectPaperAndGetId(paperId = paperId2, projectId = projectId, createdBy = testUserId)

            val result = repo.getAllProjectPapersForProject(projectId)

            assertThat(result).hasSize(2)
            assertThat(result).anyMatch { it.id == projectPaperId1 }
            assertThat(result).anyMatch { it.id == projectPaperId2 }
        }
    }

    @Nested
    inner class GetAdjacentPaperLocalId {
        @Test
        fun `When a project paper with a succeeding local paper ID exists, then the local paper ID of this paper is returned`() =
            runTest {
                val projectId =
                    insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    localPaperId = 1,
                    createdBy = testUserId,
                )
                val nextPaperId = insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId,
                    localPaperId = 3,
                    createdBy = testUserId,
                )
                val projectPaper = repo.getProjectPaper(projectId, paperId1).getOrThrow()

                val nextPaper = repo.getAdjacentPaper(
                    projectId,
                    projectPaper.localPaperId,
                    PaperNavigationDirection.NEXT,
                )

                val result = assertResultSuccess(nextPaper)
                assertEquals(nextPaperId, result.id)
                assertEquals(3, result.localPaperId)
                assertEquals(paperId2, result.paperId)
                assertEquals(projectId, result.projectId)
            }

        @Test
        fun `When no project paper with a succeeding local paper ID exists, then a FailedPreconditionException is returned`() =
            runTest {
                val projectId =
                    insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    localPaperId = 1,
                    createdBy = testUserId,
                )
                val projectPaper = repo.getProjectPaper(projectId, paperId1).getOrThrow()

                val nextPaper = repo.getAdjacentPaper(
                    projectId,
                    projectPaper.localPaperId,
                    PaperNavigationDirection.NEXT,
                )

                assertResultFailure<FailedPreconditionException>(nextPaper)
            }

        @Test
        fun `When a project paper with a preceding local paper ID exists, then the local paper ID of this paper is returned`() =
            runTest {
                val projectId =
                    insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val previousPaperId = insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    localPaperId = 1,
                    createdBy = testUserId,
                )
                insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId,
                    localPaperId = 3,
                    createdBy = testUserId,
                )
                val projectPaper = repo.getProjectPaper(projectId, paperId2).getOrThrow()

                val previousPaper = repo.getAdjacentPaper(
                    projectId,
                    projectPaper.localPaperId,
                    PaperNavigationDirection.PREVIOUS,
                )

                val result = assertResultSuccess(previousPaper)
                assertEquals(previousPaperId, result.id)
                assertEquals(1, result.localPaperId)
                assertEquals(paperId1, result.paperId)
                assertEquals(projectId, result.projectId)
            }

        @Test
        fun `When no project paper with a preceding local paper ID exists, then a FailedPreconditionException is returned`() =
            runTest {
                val projectId =
                    insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    localPaperId = 1,
                    createdBy = testUserId,
                )
                val projectPaper = repo.getProjectPaper(projectId, paperId1).getOrThrow()

                val previousPaper = repo.getAdjacentPaper(
                    projectId,
                    projectPaper.localPaperId,
                    PaperNavigationDirection.PREVIOUS,
                )

                assertResultFailure<FailedPreconditionException>(previousPaper)
            }
    }

    @Nested
    inner class GetProjectMembersWithUsers {
        @Test
        fun `When a project, a project paper and the corresponding paper exists, then the project paper with paper is correctly returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                val externalId = insertExternalId(paperId)
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId, createdBy = testUserId)

                val projectPapers = repo.getAllProjectPapersWithPapers(projectId)
                val projectPaper = repo.getProjectPaper(projectId, paperId).getOrThrow()
                val paper = paperRepo.getPaperById(paperId).getOrThrow()

                assertThat(projectPapers).hasSize(1)
                val projectPaperWithPaper = projectPapers.first()
                assertEquals(projectPaper, projectPaperWithPaper.projectPaper)
                assertEquals(paper, projectPaperWithPaper.paper)
                assertEquals(externalId, projectPaperWithPaper.paper.externalIds.single())
            }

        @Test
        fun `When not all project papers are papers of the selected project, then only the correct project papers with papers are returned`() =
            runTest {
                val projectId1 = insertProjectAndGetId(createdBy = testUserId)
                val projectId2 = insertProjectAndGetId(createdBy = testUserId)
                val paperId = insertPaperAndGetId()
                insertProjectPaperAndGetId(paperId = paperId, projectId = projectId1, createdBy = testUserId)
                val projectPaper = repo.getProjectPaper(projectId1, paperId).getOrThrow()
                val nonProjectPaperId =
                    insertProjectPaperAndGetId(paperId = paperId, projectId = projectId2, createdBy = testUserId)

                val paper = paperRepo.getPaperById(paperId).getOrThrow()
                val projectPapers = repo.getAllProjectPapersWithPapers(projectId1)

                assertThat(projectPapers).hasSize(1)
                assertThat(projectPapers).anyMatch { it.projectPaper == projectPaper }
                assertThat(projectPapers).anyMatch { it.paper == paper }
                assertThat(projectPapers).noneMatch { it.projectPaper.id == nonProjectPaperId }
            }
    }

    @Nested
    inner class AddPaperToProject {
        @Test
        fun `When a project paper is added to a project with the correct values, then the project paper is returned`() =
            runTest {
                val paperId = insertPaperAndGetId()
                val projectId = insertProjectAndGetId(createdBy = testUserId)

                val projectPaper = repo.addPaperToProject(projectId, paperId, 0, testUserId)

                assertEquals(paperId, projectPaper.paperId)
                assertEquals(projectId, projectPaper.projectId)
                assertEquals(0, projectPaper.localPaperId)
                assertEquals(0, projectPaper.stage)
                assertEquals(PaperDecision.UNREVIEWED, projectPaper.decision)
                assertEquals(testUserId, projectPaper.createdBy)
            }

        @Test
        fun `When a second project paper is added to the same project with the correct values, then the local paper ID is increased correctly`() =
            runTest {
                val paperId1 = insertPaperAndGetId()
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId2 = insertPaperAndGetId()

                repo.addPaperToProject(projectId, paperId1, 0, testUserId)
                val projectPaper2 = repo.addPaperToProject(projectId, paperId2, 0, testUserId)

                assertEquals(1, projectPaper2.localPaperId)
            }

        @Test
        fun `When a second project paper is added to another project with the correct values, then the local paper IDs are independent`() =
            runTest {
                val paperId1 = insertPaperAndGetId()
                val projectId1 = insertProjectAndGetId(createdBy = testUserId)

                val paperId2 = insertPaperAndGetId()
                val projectId2 = insertProjectAndGetId(createdBy = testUserId)

                val projectPaper1 = repo.addPaperToProject(projectId1, paperId1, 0, testUserId)
                val projectPaper2 = repo.addPaperToProject(projectId2, paperId2, 0, testUserId)

                assertEquals(0, projectPaper1.localPaperId)
                assertEquals(0, projectPaper2.localPaperId)
            }

        @Test
        fun `When existing local paper IDs are non sequential, then the next local paper ID is max plus one`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val existingPaperId1 = insertPaperAndGetId()
                val existingPaperId2 = insertPaperAndGetId()

                insertProjectPaperAndGetId(
                    paperId = existingPaperId1,
                    projectId = projectId,
                    localPaperId = 2,
                    createdBy = testUserId,
                )
                insertProjectPaperAndGetId(
                    paperId = existingPaperId2,
                    projectId = projectId,
                    localPaperId = 5,
                    createdBy = testUserId,
                )

                val paperIdToAdd = insertPaperAndGetId()

                val projectPaper = repo.addPaperToProject(projectId, paperIdToAdd, 0, testUserId)

                assertEquals(6, projectPaper.localPaperId)
            }

        @Test
        fun `When adding two project papers with the same localPaperId, then an SQLException is thrown`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val existingPaperId1 = insertPaperAndGetId()
            val existingPaperId2 = insertPaperAndGetId()

            insertProjectPaperAndGetId(
                paperId = existingPaperId1,
                projectId = projectId,
                localPaperId = 1,
                createdBy = testUserId,
            )

            val exception = assertThrows<SQLException> {
                insertProjectPaperAndGetId(
                    paperId = existingPaperId2,
                    projectId = projectId,
                    localPaperId = 1,
                    createdBy = testUserId,
                )
            }

            assertTrue(exception.isUniqueConstraintViolation())
        }
    }

    @Nested
    inner class AddPapersToProject {
        @Test
        fun `When project papers are added to a project with the correct values, then their correct number is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperId3 = insertPaperAndGetId()

                val added = repo.addPapersToProject(projectId, setOf(paperId1, paperId2, paperId3), 0, testUserId)

                assertEquals(3, added.size)
                val paper1 = repo.getProjectPaper(projectId, paperId1).getOrThrow()
                assertEquals(0, paper1.localPaperId)
                val paper2 = repo.getProjectPaper(projectId, paperId2).getOrThrow()
                assertEquals(1, paper2.localPaperId)
                val paper3 = repo.getProjectPaper(projectId, paperId3).getOrThrow()
                assertEquals(2, paper3.localPaperId)
            }

        @Test
        fun `When project papers are added to a project and some of them already exist, then the existing are skipped and new ones are added sequentially`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperId3 = insertPaperAndGetId()

                repo.addPaperToProject(projectId, paperId2, 0, testUserId)

                val added = repo.addPapersToProject(projectId, setOf(paperId1, paperId2, paperId3), 0, testUserId)

                assertEquals(2, added.size)
                val paper1 = repo.getProjectPaper(projectId, paperId1).getOrThrow()
                assertEquals(1, paper1.localPaperId)
                val paper2 = repo.getProjectPaper(projectId, paperId2).getOrThrow()
                assertEquals(0, paper2.localPaperId)
                val paper3 = repo.getProjectPaper(projectId, paperId3).getOrThrow()
                assertEquals(2, paper3.localPaperId)
            }

        @Test
        fun `When project papers are added and all of them already exist, then no papers are added to the project`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperId3 = insertPaperAndGetId()

                repo.addPapersToProject(projectId, setOf(paperId1, paperId2, paperId3), 0, testUserId)

                val added = repo.addPapersToProject(projectId, setOf(paperId1, paperId2, paperId3), 0, testUserId)

                assertEquals(0, added.size)
            }

        @Test
        fun `When project papers are added to a higher stage, then the max stage if bumped`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()

            repo.addPapersToProject(projectId, setOf(paperId), 1, testUserId)

            val project = projectRepo.getProjectById(projectId).getOrThrow()

            assertEquals(1, project.maxStage)
        }

        @Test
        fun `When project papers are added to a lower stage, then the max stage stays the same`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId, maxStage = 1)
            val paperId = insertPaperAndGetId()

            repo.addPapersToProject(projectId, setOf(paperId), 0, testUserId)

            val project = projectRepo.getProjectById(projectId).getOrThrow()

            assertEquals(1, project.maxStage)
        }

        @Test
        fun `When project papers are added to the same stage, then the max stage stays the same`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId, maxStage = 1)
            val paperId = insertPaperAndGetId()

            repo.addPapersToProject(projectId, setOf(paperId), 1, testUserId)

            val project = projectRepo.getProjectById(projectId).getOrThrow()

            assertEquals(1, project.maxStage)
        }
    }

    @Nested
    inner class GetProjectInformation {
        @Test
        fun `When there are no papers, then the project progress is 0,0`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            assertEquals(0.0f, repo.getProjectProgress(projectId))
        }

        @ParameterizedTest
        @MethodSource(
            "se.uulm.snowballr.backend.repository.association.ProjectPaperTableRepoTest#reviewDecisionProgressCases",
        )
        fun `When the only paper has a specific review decision, then the correct project progress is returned`(
            decision: PaperDecision,
            progress: Float,
        ) = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            insertProjectPaperAndGetId(paperId, projectId, createdBy = testUserId, decision = decision)
            assertEquals(progress, repo.getProjectProgress(projectId))
        }

        @Test
        fun `When half of the project papers are fully reviewed, then 0,5 is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)

            val paperId1 = insertPaperAndGetId()
            val paperId2 = insertPaperAndGetId()
            val paperId3 = insertPaperAndGetId()
            val paperId4 = insertPaperAndGetId()

            insertProjectPaperAndGetId(
                paperId1,
                projectId,
                createdBy = testUserId,
                decision = PaperDecision.UNREVIEWED,
            )
            insertProjectPaperAndGetId(
                paperId2,
                projectId,
                createdBy = testUserId,
                decision = PaperDecision.IN_REVIEW,
            )
            insertProjectPaperAndGetId(
                paperId3,
                projectId,
                createdBy = testUserId,
                decision = PaperDecision.DECLINED,
            )
            insertProjectPaperAndGetId(
                paperId4,
                projectId,
                createdBy = testUserId,
                decision = PaperDecision.ACCEPTED,
            )

            assertEquals(0.5f, repo.getProjectProgress(projectId))
        }
    }

    companion object {
        @JvmStatic
        fun reviewDecisionProgressCases(): List<Arguments> = listOf(
            Arguments.of(PaperDecision.UNREVIEWED, 0.0f),
            Arguments.of(PaperDecision.IN_REVIEW, 0.0f),
            Arguments.of(PaperDecision.ACCEPTED, 1.0f),
            Arguments.of(PaperDecision.DECLINED, 1.0f),
        )
    }

    @Nested
    inner class UpdateProjectPaperDecisionTest {
        @Test
        fun `When a project paper decision is updated, then the project paper is updated`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId)
            val paperId = insertPaperAndGetId()
            insertProjectPaperAndGetId(
                paperId,
                projectId,
                decision = PaperDecision.IN_REVIEW,
                createdBy = testUserId,
            )

            repo.updateProjectPaperDecision(projectId, paperId, PaperDecision.ACCEPTED)

            val projectPaper = assertResultSuccess(repo.getProjectPaper(projectId, paperId))
            assertEquals(PaperDecision.ACCEPTED, projectPaper.decision)
        }
    }

    @Nested
    inner class GetSubsequentProjectPapersTest {
        @Test
        fun `When subsequent projectPapers are found, then a list of only the subsequent project papers is returned`() =
            runTest {
                val projectId = insertProjectAndGetId(createdBy = testUserId, maxStage = 2)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperId3 = insertPaperAndGetId()
                val paperId4 = insertPaperAndGetId()
                val paperId5 = insertPaperAndGetId()

                val currentId = insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId,
                    localPaperId = 2,
                    stage = 1,
                    createdBy = testUserId,
                )
                val nextInSameStageId = insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId,
                    localPaperId = 3,
                    stage = 1,
                    createdBy = testUserId,
                )
                val nextInHigherStageId = insertProjectPaperAndGetId(
                    paperId = paperId3,
                    projectId = projectId,
                    localPaperId = 1,
                    stage = 2,
                    createdBy = testUserId,
                )
                val lowerStageId = insertProjectPaperAndGetId(
                    paperId = paperId4,
                    projectId = projectId,
                    localPaperId = 4,
                    stage = 0,
                    createdBy = testUserId,
                )
                val sameStageLowerId = insertProjectPaperAndGetId(
                    paperId = paperId5,
                    projectId = projectId,
                    localPaperId = 0,
                    stage = 1,
                    createdBy = testUserId,
                )

                val projectPaperIds = repo.getSubsequentProjectPapers(projectId, 2, 1).map { it.id }

                assertThat(projectPaperIds).hasSize(2)
                assertThat(projectPaperIds).containsExactly(nextInSameStageId, nextInHigherStageId)
                assertThat(projectPaperIds).doesNotContain(currentId, lowerStageId, sameStageLowerId)
            }

        @Test
        fun `When no subsequent projectPapers are found, then an empty list is returned`() = runTest {
            val projectId = insertProjectAndGetId(createdBy = testUserId, maxStage = 2)
            val paperId1 = insertPaperAndGetId()
            insertProjectPaperAndGetId(
                paperId = paperId1,
                projectId = projectId,
                localPaperId = 1,
                stage = 0,
                createdBy = testUserId,
            )

            val projectPaperIds = repo.getSubsequentProjectPapers(projectId, 0, 1).map { it.id }

            assertThat(projectPaperIds).isEmpty()
        }

        @Test
        fun `When subsequent projectPapers are found, then only the project papers in the correct project are returned`() =
            runTest {
                val projectId1 = insertProjectAndGetId(createdBy = testUserId, maxStage = 2)
                val projectId2 = insertProjectAndGetId(createdBy = testUserId)
                val paperId1 = insertPaperAndGetId()
                val paperId2 = insertPaperAndGetId()
                val paperId3 = insertPaperAndGetId()
                val currentId = insertProjectPaperAndGetId(
                    paperId = paperId1,
                    projectId = projectId1,
                    localPaperId = 0,
                    stage = 1,
                    createdBy = testUserId,
                )
                val nextProjectPaperId = insertProjectPaperAndGetId(
                    paperId = paperId2,
                    projectId = projectId1,
                    localPaperId = 1,
                    stage = 2,
                    createdBy = testUserId,
                )
                val projectPaperIndifferentProjectId = insertProjectPaperAndGetId(
                    paperId = paperId3,
                    projectId = projectId2,
                    localPaperId = 0,
                    stage = 1,
                    createdBy = testUserId,
                )

                val projectPaperIds = repo.getSubsequentProjectPapers(projectId1, 0, 1).map { it.id }

                assertThat(projectPaperIds).hasSize(1)
                assertThat(projectPaperIds).containsExactly(nextProjectPaperId)
                assertThat(projectPaperIds).doesNotContain(currentId, projectPaperIndifferentProjectId)
            }
    }
}
