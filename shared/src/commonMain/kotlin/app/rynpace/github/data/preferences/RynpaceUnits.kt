package app.rynpace.github.data.preferences

enum class WeightUnit(val label: String) {
    KG("kg"),
    LB("lb")
}

enum class LengthUnit(val label: String) {
    CM("cm"),
    IN("in")
}

enum class DistanceUnit(val label: String) {
    KM("km"),
    MI("mi")
}

enum class WaterUnit(val label: String) {
    ML("mL"),
    OZ("fl oz")
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System")
}

enum class AvatarGender(val label: String) {
    MALE("Male"),
    FEMALE("Female")
}
