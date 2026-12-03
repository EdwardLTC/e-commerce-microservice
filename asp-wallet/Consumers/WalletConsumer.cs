using asp_wallet.Attributes;
using asp_wallet.Services;
using com.example.order;
using com.example.stock;
using Confluent.Kafka;

namespace asp_wallet.Consumers;

public class WalletConsumer(IServiceScopeFactory scopeFactory, ILogger<WalletConsumer> logger)
{
	[KafkaTopic("order.created", typeof(OrderCreatedEvent))]
	public async Task OnOrderCreated(OrderCreatedEvent evt, IConsumer<string, byte[]> consumer, ConsumeResult<string, byte[]> cr)
	{
		if (!Guid.TryParse(evt.customer_id, out Guid customerId))
		{
			logger.LogWarning("Invalid customer_id {CustomerId} on order.created {OrderId}", evt.customer_id, evt.order_id);
			consumer.Commit(cr);
			return;
		}

		using IServiceScope scope = scopeFactory.CreateScope();
		WalletsService walletsService = scope.ServiceProvider.GetRequiredService<WalletsService>();

		await walletsService.ProcessOrderCreatedAsync(customerId, (decimal)evt.temporary_price, evt.order_id);
		consumer.Commit(cr);
	}

	[KafkaTopic("stock.reduction.fail", typeof(StockReductionFailedEvent))]
	public async Task OnStockReductionFailed(StockReductionFailedEvent evt, IConsumer<string, byte[]> consumer, ConsumeResult<string, byte[]> cr)
	{
		using IServiceScope scope = scopeFactory.CreateScope();
		WalletsService walletsService = scope.ServiceProvider.GetRequiredService<WalletsService>();

		await walletsService.RefundOrderAsync(evt.order_id, evt.message);
		consumer.Commit(cr);
	}

	[KafkaTopic("order.placed", typeof(OrderPlacedEvent))]
	public async Task OnOrderPlaced(OrderPlacedEvent evt, IConsumer<string, byte[]> consumer, ConsumeResult<string, byte[]> cr)
	{
		if (evt.payouts == null || evt.payouts.Count == 0)
		{
			consumer.Commit(cr);
			return;
		}

		using IServiceScope scope = scopeFactory.CreateScope();
		WalletsService walletsService = scope.ServiceProvider.GetRequiredService<WalletsService>();

		foreach (SellerPayout payout in evt.payouts)
		{
			if (!Guid.TryParse(payout.seller_id, out Guid sellerId))
			{
				logger.LogWarning("Invalid seller_id {SellerId} on order.placed {OrderId}", payout.seller_id, evt.order_id);
				continue;
			}

			await walletsService.CreditSellerPayoutAsync(sellerId, (decimal)payout.amount, evt.order_id);
		}

		consumer.Commit(cr);
	}
}
