package se.uulm.snowballr.backend.repository.association

import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.select
import se.uulm.snowballr.backend.db.IDatabase
import se.uulm.snowballr.backend.table.association.CitationTable
import se.uulm.snowballr.backend.table.association.ProjectPaperTable
import java.util.UUID

/**
 * Defines an interface for repository operations related to the [CitationTable].
 *
 * This interface provides abstraction for handling persistence and retrieval operations for citations of papers. By
 * using this interface, the functionality for managing papers can remain decoupled from the specifics of the database
 * layer.
 */
interface ICitationTableRepo {
    /**
     * Returns the backward references of a paper by its ID.
     */
    suspend fun getBackwardReferencedPaperIdsOfPaperById(id: UUID): List<UUID>

    /**
     * Returns the backward references of all papers in the project with the given [projectId], keyed by the ID of the
     * citing paper. Papers without backward references are not contained in the map.
     */
    suspend fun getBackwardsReferencedPaperIdsOfProjectPapers(projectId: UUID): Map<UUID, List<UUID>>

    /**
     * Returns the forward references of a paper by its ID.
     */
    suspend fun getForwardReferencedPaperIdsOfPaperById(id: UUID): List<UUID>

    /**
     * Adds a list of backward references: records that paper [id] cites all [citedPaperIds].
     *
     * This call is idempotent. If one or more references already exist, no exception will be thrown.
     * @return The number of added references.
     */
    suspend fun addBackwardReferencedPapers(id: UUID, citedPaperIds: List<UUID>): Int

    /**
     * Adds a list of forward references: records that all [citingPaperIds] cite paper [id].
     *
     * This call is idempotent. If one or more references already exist, no exception will be thrown.
     * @return The number of added references.
     */
    suspend fun addForwardReferencedPapers(id: UUID, citingPaperIds: List<UUID>): Int
}

/**
 * Repository implementation for managing the [CitationTable] in the database.
 *
 * This class provides functionality to handle persistence and retrieval operations for citations of papers by
 * leveraging the database abstraction defined in [IDatabase]. It facilitates CRUD operations on citations of papers and
 * ensures database transactions are handled properly.
 *
 * @param db The database abstraction used for executing queries within a transaction.
 */
class CitationTableRepo(
    private val db: IDatabase,
) : ICitationTableRepo {
    override suspend fun getBackwardReferencedPaperIdsOfPaperById(id: UUID): List<UUID> = db.query {
        CitationTable
            .select(CitationTable.citedPaperId)
            .where { CitationTable.paperId eq id }
            .map { it[CitationTable.citedPaperId].value }
            .toList()
    }

    override suspend fun getBackwardsReferencedPaperIdsOfProjectPapers(projectId: UUID): Map<UUID, List<UUID>> =
        db.query {
            CitationTable
                .join(
                    ProjectPaperTable,
                    JoinType.INNER,
                    onColumn = CitationTable.paperId,
                    otherColumn = ProjectPaperTable.paperId,
                ).select(CitationTable.paperId, CitationTable.citedPaperId)
                .where { ProjectPaperTable.projectId eq projectId }
                .groupBy({ it[CitationTable.paperId].value }, { it[CitationTable.citedPaperId].value })
        }

    override suspend fun getForwardReferencedPaperIdsOfPaperById(id: UUID): List<UUID> = db.query {
        CitationTable
            .select(CitationTable.paperId)
            .where { CitationTable.citedPaperId eq id }
            .map { it[CitationTable.paperId].value }
            .toList()
    }

    override suspend fun addBackwardReferencedPapers(id: UUID, citedPaperIds: List<UUID>) = db.query {
        CitationTable.batchInsert(citedPaperIds, ignore = true) { citedPaperId ->
            this[CitationTable.paperId] = id
            this[CitationTable.citedPaperId] = citedPaperId
        }.size
    }

    override suspend fun addForwardReferencedPapers(id: UUID, citingPaperIds: List<UUID>) = db.query {
        CitationTable.batchInsert(citingPaperIds, ignore = true) { citingPaperId ->
            this[CitationTable.paperId] = citingPaperId
            this[CitationTable.citedPaperId] = id
        }.size
    }
}
