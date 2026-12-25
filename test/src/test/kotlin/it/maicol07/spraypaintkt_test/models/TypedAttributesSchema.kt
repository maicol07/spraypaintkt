package it.maicol07.spraypaintkt_test.models

import it.maicol07.spraypaintkt_annotation.Attr
import it.maicol07.spraypaintkt_annotation.ResourceSchema

/** Covers generated attribute casts; the test module compiles with `allWarningsAsErrors`. */
@ResourceSchema("typed-attributes", "typed-attributes")
interface TypedAttributesSchema {
    @Attr
    val payload: Map<String, Any?>

    @Attr
    val scores: List<Int>

    @Attr
    val entries: List<Map<String, Any?>>

    @Attr
    val ratingDetails: Any?

    @Attr
    val rate: Float

    @Attr
    val amount: Double?
}
