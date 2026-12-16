package com.ecommerce.springboot.product.dto

import com.ecommerce.springboot.product.helpers.FromGrpcRequest
import com.ecommerce.springboot.product.v1.ProductOuterClass.GetProductsBySellerRequest
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import org.springframework.format.annotation.NumberFormat

data class GetProductsBySellerDto(
    @field:NotBlank
    val sellerId: String,

    @field:NumberFormat(style = NumberFormat.Style.NUMBER)
    @field:Min(0)
    val skip: Int,

    @field:NumberFormat(style = NumberFormat.Style.NUMBER)
    @field:Min(1)
    @field:Max(100)
    val take: Int
) {
    companion object : FromGrpcRequest<GetProductsBySellerRequest, GetProductsBySellerDto> {
        override fun from(request: GetProductsBySellerRequest): GetProductsBySellerDto {
            return GetProductsBySellerDto(
                sellerId = request.sellerId.value,
                skip = if (request.hasSkip()) request.skip.value else 0,
                take = if (request.hasTake()) request.take.value else 50
            )
        }
    }
}
