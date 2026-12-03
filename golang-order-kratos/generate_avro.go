package main

//go:generate gogen-avro --package avro ./gen/avro ../.avro/order.created.avsc ../.avro/order.placed.avsc ../.avro/stock.reduction.success.avsc ../.avro/stock.reduction.fail.avsc ../.avro/payment.success.avsc ../.avro/payment.fail.avsc
