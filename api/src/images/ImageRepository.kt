package com.example.images

import com.example.cars.Cars
import com.example.cars.createCars
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Expression
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.wrapAsExpression
import org.jetbrains.exposed.v1.exceptions.ExposedSQLException
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import javax.sql.DataSource

private const val FOREIGN_KEY_VIOLATION = "23503"

// Only the url is kept in the database; the file lives in the directory under the same random name.
// Deleting the car takes its rows along.
internal object Images : Table("images") {
    val id = integer("id").autoIncrement()
    val carId = integer("car_id").references(Cars.id, onDelete = ReferenceOption.CASCADE)
    val fileName = text("file_name").uniqueIndex("images_file_name_key")
    val url = text("url")
    override val primaryKey = PrimaryKey(id)
}

private fun ResultRow.toImage() = Image(this[Images.id], this[Images.carId], this[Images.url])

// Also used by the lists that show a car's photo (reservations, trips), so the table exists before they query it.
internal fun Database.createImages() {
    createCars() // images reference cars
    transaction(this) { SchemaUtils.create(Images) }
}

/**
 * The url of the first photo (the oldest) of the car in [carId], null when it has none. A subquery to select next to
 * the other columns, so a list gets every row's photo in its own query instead of one query per row.
 */
internal fun firstPhotoUrl(carId: Column<Int>): Expression<String?> =
    wrapAsExpression(Images.select(Images.url).where { Images.carId eq carId }.orderBy(Images.id).limit(1))

class ImageRepository(dataSource: DataSource, private val directory: Path) {
    private val db = Database.connect(dataSource)

    init {
        db.createImages()
        Files.createDirectories(directory)
    }

    // The file name is generated here, never taken from the client, so it can't point outside the directory.
    // null when the car was deleted meanwhile.
    fun add(carId: Int, type: ImageType, bytes: ByteArray): Image? {
        val fileName = "${UUID.randomUUID()}.${type.extension}"
        val file = directory.resolve(fileName)
        Files.write(file, bytes)
        return try {
            transaction(db) {
                Images.insert {
                    it[Images.carId] = carId
                    it[Images.fileName] = fileName
                    it[url] = "/images/$fileName"
                }.resultedValues!!.single().toImage()
            }
        } catch (e: ExposedSQLException) {
            Files.deleteIfExists(file)
            if (e.sqlState == FOREIGN_KEY_VIOLATION) null else throw e
        }
    }

    // The first photo of each of these cars in one query, by car id. A car without photos (or an unknown id) is not in the map.
    fun firstPhotoUrls(carIds: Collection<Int>): Map<Int, String> = transaction(db) {
        if (carIds.isEmpty()) return@transaction emptyMap()
        val photo = firstPhotoUrl(Cars.id)
        Cars.select(Cars.id, photo).where { Cars.id inList carIds }
            .mapNotNull { row -> row[photo]?.let { row[Cars.id] to it } }.toMap()
    }

    fun forCar(carId: Int): List<Image> = transaction(db) { Images.selectAll().where { Images.carId eq carId }.orderBy(Images.id).map { it.toImage() } }

    // Looked up by file name in the table, so a name that isn't ours (like ../x) finds nothing.
    fun file(fileName: String): Path? {
        val known = transaction(db) { !Images.selectAll().where { Images.fileName eq fileName }.empty() }
        return if (known) directory.resolve(fileName) else null
    }

    /**
     * Deletes one photo of the car by its file name (the last part of its url): the row, then the file. False when the car
     * has no photo with that name, also when it is on another car, so a photo can only be deleted through the car it is on.
     * Like file, the name is only looked up in the table, so a name like ../x never reaches the disk.
     * The row goes first: a file without a row is never served, a row without its file would be listed but broken.
     */
    fun delete(carId: Int, fileName: String): Boolean {
        // Two deletes at once: only the one that removed the row answers true and deletes the file.
        val deleted = transaction(db) { Images.deleteWhere { (Images.fileName eq fileName) and (Images.carId eq carId) } } > 0
        if (deleted) runCatching { Files.deleteIfExists(directory.resolve(fileName)) }
        return deleted
    }

    // Call after the car is deleted: the rows are gone with it, the files are not.
    // shortcut: files of a car removed by deleting its owner's account stay on disk, sweep them when disk space matters.
    fun deleteFiles(images: List<Image>) = images.forEach { runCatching { Files.deleteIfExists(directory.resolve(it.url.substringAfterLast('/'))) } }
}
