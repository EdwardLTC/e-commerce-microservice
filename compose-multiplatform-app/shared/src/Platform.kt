package edward.ecommerce.app

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
