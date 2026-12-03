package com.ecommerce.springboot.product.services

import com.ecommerce.springboot.product.dto.CreateVariantDto
import com.ecommerce.springboot.product.dto.GetVariantByIdsDto
import com.ecommerce.springboot.product.helpers.safeValidatedCall
import com.ecommerce.springboot.product.repositories.VariantRepository
import com.ecommerce.springboot.product.v1.ProductOuterClass
import com.ecommerce.springboot.product.v1.ProductOuterClass.CreateVariantRequest
import com.ecommerce.springboot.product.v1.ProductOuterClass.CreateVariantResponse
import com.ecommerce.springboot.product.v1.VariantServiceGrpcKt.VariantServiceCoroutineImplBase
import net.devh.boot.grpc.server.service.GrpcService

@GrpcService
final class VariantService(
    private val variantRepository: VariantRepository,
) : VariantServiceCoroutineImplBase() {
    override suspend fun createVariant(request: CreateVariantRequest): CreateVariantResponse =
        safeValidatedCall(request, CreateVariantDto) { dto ->
            val variantId = variantRepository.create(dto)
            return@safeValidatedCall CreateVariantResponse.newBuilder().setId(variantId.toString())
                .build()
        }

    override suspend fun getVariantsByIds(request: ProductOuterClass.GetVariantByIdsRequest): ProductOuterClass.GetVariantsResponse =
        safeValidatedCall(request, GetVariantByIdsDto) { dto ->
            val variants = variantRepository.getByVariantIds(dto.ids)
            val responseBuilder = ProductOuterClass.GetVariantsResponse.newBuilder()
            variants.forEach {
                responseBuilder.addVariants(
                    ProductOuterClass.GetVariantsResponse.Variant.newBuilder()
                        .setId(it.id.toString())
                        .setSku(it.sku)
                        .setPrice(it.price)
                        .setSalePrice(it.salePrice)
                        .setMediaUrl(it.mediaUrl)
                        .setProductId(it.productId.toString())
                        .setProductName(it.productName)
                        .setSellerId(it.sellerId)
                        .build()
                )
            }
            return@safeValidatedCall responseBuilder.build()
        }

}