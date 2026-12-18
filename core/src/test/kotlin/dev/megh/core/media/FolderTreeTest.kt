package dev.megh.core.media

import dev.megh.core.drive.DriveFile
import dev.megh.core.drive.LibrarySnapshot
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderTreeTest {
    private fun file(id: String, parent: String?, mime: String = "video/mp4") =
        DriveFile(id, if (mime.startsWith("video/")) "$id.mp4" else id, mime, parents = parent?.let { listOf(it) })

    // My Drive (root) › Movies › Allu Arjun › film; Movies › Empty; a shared drive; a file shared with me.
    private val snapshot = LibrarySnapshot(
        files = listOf(
            file("film1", "allu"),
            file("film2", "allu"),
            file("top", "root"),
            file("team", "drive1"),
            file("gift", "someone-elses-folder"),
            file("notes", "movies", "application/pdf"),
            file("doc", "allu", "application/msword"), // not something Megh shows
        ),
        folderNames = mapOf("movies" to "Movies", "allu" to "Allu Arjun", "empty" to "Empty"),
        rootFolderId = "root",
        folderParents = mapOf("movies" to "root", "allu" to "movies", "empty" to "movies"),
        sharedDrives = mapOf("drive1" to "Family"),
    )
    private val tree = FolderTree(snapshot)

    @Test
    fun `roots are My Drive, shared drives, then Shared with me`() {
        assertEquals(listOf("My Drive", "Family", "Shared with me"), tree.roots.map { it.name })
        assertEquals(4, tree.roots.first().count)
    }

    @Test
    fun `folders mirror Drive, empty ones left out`() {
        assertEquals(listOf("Movies"), tree.folders(FolderTree.MY_DRIVE).map { it.name })
        assertEquals(listOf("Allu Arjun"), tree.folders("movies").map { it.name })
        assertEquals(listOf("film1", "film2"), tree.files("allu").map { it.id })
        assertEquals(listOf("notes"), tree.files("movies").map { it.id })
    }

    @Test
    fun `the breadcrumb runs from the root`() {
        assertEquals(listOf("My Drive", "Movies", "Allu Arjun"), tree.path("allu").map { it.name })
    }

    @Test
    fun `combined accounts each get their own My Drive`() {
        val a = LibrarySnapshot(listOf(file("x", "rootA")), emptyMap(), "rootA")
        val b = LibrarySnapshot(listOf(file("y", "b1")), mapOf("b1" to "Films"), "rootB", mapOf("b1" to "rootB"))
        val combined = FolderTree(LibrarySnapshot.combine(mapOf("ann@gmail.com" to a, "bob@gmail.com" to b)))
        assertEquals(listOf("My Drive · ann", "My Drive · bob"), combined.roots.map { it.name })
        assertEquals(listOf("Films"), combined.folders(combined.roots[1].id).map { it.name })
        assertEquals("bob@gmail.com", combined.files("b1").single().account)
    }

    @Test
    fun `a listing that differs only in signed thumbnail links counts as unchanged`() {
        fun withLink(s: LibrarySnapshot, tag: String) = s.copy(files = s.files.map { it.copy(thumbnailLink = "https://lh3.googleusercontent.com/$tag/${it.id}=s220") })
        val monday = withLink(snapshot, "sigA")
        assert(withLink(snapshot, "sigB").sameApartFromThumbnails(monday))
        assert(!snapshot.copy(files = snapshot.files.drop(1)).sameApartFromThumbnails(snapshot))
        assert(!monday.copy(files = monday.files.map { if (it.id == "top") it.copy(name = "renamed.mp4") else it }).sameApartFromThumbnails(monday))
        assert(!snapshot.copy(folderNames = snapshot.folderNames + ("x" to "New")).sameApartFromThumbnails(snapshot))
        assert(!snapshot.sameApartFromThumbnails(null))
    }

    @Test
    fun `a file listed twice, or shared with two accounts, shows once`() {
        // The folder grid keys cards by file id and crashed on a repeat.
        val twice = LibrarySnapshot(listOf(file("gd", "b1"), file("gd", "b1")), mapOf("b1" to "GD Flix"), "rootA", mapOf("b1" to "rootA"))
        assertEquals(listOf("gd"), FolderTree(LibrarySnapshot.combine(mapOf("ann@gmail.com" to twice))).files("b1").map { it.id })
        val shared = LibrarySnapshot(listOf(file("gd", "b1")), mapOf("b1" to "GD Flix"), "rootB", mapOf("b1" to "rootA"))
        val both = LibrarySnapshot.combine(mapOf("ann@gmail.com" to twice, "bob@gmail.com" to shared))
        assertEquals(listOf("gd"), both.files.map { it.id })
        assertEquals("ann@gmail.com", both.files.single().account)
    }

    @Test
    fun `a library saved before folder parents were kept stays in its own My Drive`() {
        val old = LibrarySnapshot(listOf(file("f", "movies")), mapOf("movies" to "Movies"), "root")
        val tree = FolderTree(old)
        assertEquals(listOf("My Drive"), tree.roots.map { it.name })
        assertEquals(listOf("Movies"), tree.folders(FolderTree.MY_DRIVE).map { it.name })
    }

    @Test
    fun `files in a folder that isn't yours are under Shared with me`() {
        assertEquals(listOf("gift"), tree.files(FolderTree.SHARED_WITH_ME).map { it.id })
    }
}
