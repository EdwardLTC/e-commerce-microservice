using System.Data;
using asp_wallet.Attributes;
using asp_wallet.Contexts;
using asp_wallet.Kafka;
using asp_wallet.Models;
using Com.Ecommerce.Aspnet.Wallet;
using com.example.payment;
using Google.Protobuf.WellKnownTypes;
using Grpc.Core;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Storage;
using WalletEntity = asp_wallet.Models.Wallet;
using WalletTransactionEntity = asp_wallet.Models.WalletTransaction;
using WalletTransactionProto = Com.Ecommerce.Aspnet.Wallet.WalletTransaction;

namespace asp_wallet.Services;

[GrpcService]
public class WalletsService(WalletDbContext dbContext) : WalletService.WalletServiceBase
{
	public override async Task<WalletSummary> GetWallet(GetWalletRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		WalletEntity wallet = await GetOrCreateWalletAsync(userId);
		return MapWalletSummary(wallet);
	}

	public override async Task<ListWalletTransactionsResponse> ListWalletTransactions(
		ListWalletTransactionsRequest request,
		ServerCallContext context)
	{
		if (!Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		int page = Math.Max(1, request.Page);
		int pageSize = request.PageSize <= 0 ? 20 : Math.Min(request.PageSize, 100);

		IQueryable<WalletTransactionEntity> query = dbContext.WalletTransactions
			.AsNoTracking()
			.Where(t => t.UserId == userId);

		int totalCount = await query.CountAsync();
		List<WalletTransactionEntity> items = await query
			.OrderByDescending(t => t.CreatedAt)
			.Skip((page - 1) * pageSize)
			.Take(pageSize)
			.ToListAsync();

		ListWalletTransactionsResponse response = new() { TotalCount = totalCount };
		response.Transactions.AddRange(items.Select(MapTransaction));
		return response;
	}

	public async Task ProcessOrderCreatedAsync(Guid userId, decimal amount, string orderId)
	{
		await using IDbContextTransaction transaction =
			await dbContext.Database.BeginTransactionAsync(IsolationLevel.Serializable);

		bool alreadyHandled = await dbContext.OutboxMessages
			.AnyAsync(m => m.AggregateId == orderId && (m.Topic == "payment.success" || m.Topic == "payment.fail"));
		if (alreadyHandled)
		{
			await transaction.CommitAsync();
			return;
		}

		if (amount <= 0)
		{
			await EnqueuePaymentFailedCoreAsync(orderId, "Order amount must be greater than zero");
			await dbContext.SaveChangesAsync();
			await transaction.CommitAsync();
			return;
		}

		WalletEntity? wallet = await dbContext.Wallets
			.FromSqlInterpolated($"SELECT * FROM wallets.wallets WHERE user_id = {userId} FOR UPDATE")
			.FirstOrDefaultAsync();

		if (wallet == null)
		{
			wallet = new WalletEntity { UserId = userId };
			dbContext.Wallets.Add(wallet);
			await dbContext.SaveChangesAsync();
		}

		if (wallet.Status == WalletAccountStatus.Frozen)
		{
			await EnqueuePaymentFailedCoreAsync(orderId, "Wallet is frozen");
			await dbContext.SaveChangesAsync();
			await transaction.CommitAsync();
			return;
		}

		if (wallet.AvailableBalance < amount)
		{
			await EnqueuePaymentFailedCoreAsync(orderId,
				$"Insufficient balance. Available: {wallet.AvailableBalance}, Required: {amount}");
			await dbContext.SaveChangesAsync();
			await transaction.CommitAsync();
			return;
		}

		wallet.AvailableBalance -= amount;
		wallet.Version += 1;

		dbContext.WalletTransactions.Add(new WalletTransactionEntity
		{
			WalletId = wallet.Id,
			UserId = userId,
			IdempotencyKey = $"order-pay:{orderId}",
			Type = WalletTransactionType.OrderPayment,
			Direction = WalletTransactionDirection.Debit,
			Amount = amount,
			BalanceAfter = wallet.AvailableBalance,
			ReferenceType = "ORDER",
			ReferenceId = orderId,
			Description = $"Payment for order {orderId}"
		});

		byte[] payload = AvroMessageSerializer.Serialize(new PaymentSuccessEvent { order_id = orderId });
		dbContext.OutboxMessages.Add(OutboxMessage.Create("payment.success", orderId, orderId, payload));

		await dbContext.SaveChangesAsync();
		await transaction.CommitAsync();
	}

	public async Task RefundOrderAsync(string orderId, string reason)
	{
		await using IDbContextTransaction transaction =
			await dbContext.Database.BeginTransactionAsync(IsolationLevel.Serializable);

		string refundKey = $"order-refund:{orderId}";
		bool alreadyRefunded = await dbContext.WalletTransactions.AnyAsync(t => t.IdempotencyKey == refundKey);
		if (alreadyRefunded)
		{
			await transaction.CommitAsync();
			return;
		}

		WalletTransactionEntity? paymentTx = await dbContext.WalletTransactions
			.AsNoTracking()
			.FirstOrDefaultAsync(t => t.IdempotencyKey == $"order-pay:{orderId}");

		if (paymentTx == null)
		{
			await transaction.CommitAsync();
			return;
		}

		WalletEntity wallet = await dbContext.Wallets
			.FromSqlInterpolated($"SELECT * FROM wallets.wallets WHERE id = {paymentTx.WalletId} FOR UPDATE")
			.FirstAsync();

		wallet.AvailableBalance += paymentTx.Amount;
		wallet.Version += 1;

		dbContext.WalletTransactions.Add(new WalletTransactionEntity
		{
			WalletId = wallet.Id,
			UserId = wallet.UserId,
			IdempotencyKey = refundKey,
			Type = WalletTransactionType.OrderRefund,
			Direction = WalletTransactionDirection.Credit,
			Amount = paymentTx.Amount,
			BalanceAfter = wallet.AvailableBalance,
			ReferenceType = "ORDER",
			ReferenceId = orderId,
			Description = string.IsNullOrWhiteSpace(reason)
				? $"Refund for failed order {orderId}"
				: $"Refund for failed order {orderId}: {reason}"
		});

		await dbContext.SaveChangesAsync();
		await transaction.CommitAsync();
	}

	public async Task CreditSellerPayoutAsync(Guid sellerId, decimal amount, string orderId)
	{
		if (amount <= 0) return;

		await using IDbContextTransaction transaction =
			await dbContext.Database.BeginTransactionAsync(IsolationLevel.Serializable);

		string payoutKey = $"seller-payout:{orderId}:{sellerId}";
		bool alreadyCredited = await dbContext.WalletTransactions.AnyAsync(t => t.IdempotencyKey == payoutKey);
		if (alreadyCredited)
		{
			await transaction.CommitAsync();
			return;
		}

		WalletEntity? wallet = await dbContext.Wallets
			.FromSqlInterpolated($"SELECT * FROM wallets.wallets WHERE user_id = {sellerId} FOR UPDATE")
			.FirstOrDefaultAsync();

		if (wallet == null)
		{
			wallet = new WalletEntity { UserId = sellerId };
			dbContext.Wallets.Add(wallet);
			await dbContext.SaveChangesAsync();
		}

		wallet.AvailableBalance += amount;
		wallet.Version += 1;

		dbContext.WalletTransactions.Add(new WalletTransactionEntity
		{
			WalletId = wallet.Id,
			UserId = sellerId,
			IdempotencyKey = payoutKey,
			Type = WalletTransactionType.SellerPayout,
			Direction = WalletTransactionDirection.Credit,
			Amount = amount,
			BalanceAfter = wallet.AvailableBalance,
			ReferenceType = "ORDER",
			ReferenceId = orderId,
			Description = $"Seller payout for order {orderId} (subtotal without tax)"
		});

		await dbContext.SaveChangesAsync();
		await transaction.CommitAsync();
	}

	Task EnqueuePaymentFailedCoreAsync(string orderId, string reason)
	{
		byte[] payload = AvroMessageSerializer.Serialize(new PaymentFailedEvent
		{
			order_id = orderId,
			fail_reason = reason
		});
		dbContext.OutboxMessages.Add(OutboxMessage.Create("payment.fail", orderId, orderId, payload));
		return Task.CompletedTask;
	}

	async Task<WalletEntity> GetOrCreateWalletAsync(Guid userId)
	{
		WalletEntity? wallet = await dbContext.Wallets
			.AsNoTracking()
			.FirstOrDefaultAsync(w => w.UserId == userId);

		if (wallet != null) return wallet;

		wallet = new WalletEntity { UserId = userId };
		dbContext.Wallets.Add(wallet);
		await dbContext.SaveChangesAsync();
		return wallet;
	}

	static WalletSummary MapWalletSummary(WalletEntity wallet) => new()
	{
		Id = wallet.Id.ToString(),
		UserId = wallet.UserId.ToString(),
		Currency = wallet.Currency,
		AvailableBalance = (double)wallet.AvailableBalance,
		PendingBalance = (double)wallet.PendingBalance,
		Status = (WalletStatus)(short)wallet.Status,
		CreatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(wallet.CreatedAt, DateTimeKind.Utc)),
		UpdatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(wallet.UpdatedAt, DateTimeKind.Utc))
	};

	static WalletTransactionProto MapTransaction(WalletTransactionEntity tx) => new()
	{
		Id = tx.Id.ToString(),
		WalletId = tx.WalletId.ToString(),
		UserId = tx.UserId.ToString(),
		Type = (TransactionType)(short)tx.Type,
		Direction = (TransactionDirection)(short)tx.Direction,
		Amount = (double)tx.Amount,
		BalanceAfter = (double)tx.BalanceAfter,
		ReferenceType = tx.ReferenceType,
		ReferenceId = tx.ReferenceId,
		Description = tx.Description,
		CreatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(tx.CreatedAt, DateTimeKind.Utc))
	};
}
