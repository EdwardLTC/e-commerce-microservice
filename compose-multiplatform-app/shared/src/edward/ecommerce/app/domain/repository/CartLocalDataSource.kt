package edward.ecommerce.app.domain.repository

interface CartLocalDataSource {
    suspend fun read(): String?
    suspend fun write(contents: String?)
}

class InMemoryCartDataSource : CartLocalDataSource {
    private var contents: String? = null

    override suspend fun read(): String? = contents

    override suspend fun write(contents: String?) {
        this.contents = contents
    }
}
