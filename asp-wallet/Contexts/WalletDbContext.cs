using asp_wallet.Models;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.ChangeTracking;

namespace asp_wallet.Contexts;

public class WalletDbContext(DbContextOptions<WalletDbContext> options) : DbContext(options)
{
	public DbSet<Wallet> Wallets { get; set; }
	public DbSet<WalletTransaction> WalletTransactions { get; set; }
	public DbSet<OutboxMessage> OutboxMessages { get; set; }

	public override int SaveChanges()
	{
		ApplyChangeTrackerHook();
		return base.SaveChanges();
	}

	public override async Task<int> SaveChangesAsync(CancellationToken cancellationToken = default)
	{
		ApplyChangeTrackerHook();
		return await base.SaveChangesAsync(cancellationToken);
	}

	protected override void OnModelCreating(ModelBuilder modelBuilder)
	{
		modelBuilder.HasDefaultSchema("wallets");

		base.OnModelCreating(modelBuilder);

		modelBuilder.Entity<Wallet>(entity =>
		{
			entity.Property(w => w.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.Property(w => w.Currency).HasDefaultValue("VND");
			entity.Property(w => w.Status)
				.HasDefaultValue(WalletAccountStatus.Active)
				.HasSentinel(WalletAccountStatus.Active);
		});

		modelBuilder.Entity<WalletTransaction>(entity =>
		{
			entity.Property(t => t.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.HasOne(t => t.Wallet)
				.WithMany(w => w.Transactions)
				.HasForeignKey(t => t.WalletId)
				.OnDelete(DeleteBehavior.Cascade);
			entity.HasIndex(t => new { t.UserId, t.CreatedAt });
			entity.HasIndex(t => new { t.ReferenceType, t.ReferenceId });
		});

		modelBuilder.Entity<OutboxMessage>(entity =>
		{
			entity.Property(o => o.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.Property(o => o.Attempts).HasDefaultValue(0);
			entity.Property(o => o.Status).HasDefaultValue(OutboxStatus.Pending);
			entity.HasIndex(o => new { o.AggregateId, o.Topic }).IsUnique();
			entity.HasIndex(o => new { o.Status, o.CreatedAt });
		});
	}

	void ApplyChangeTrackerHook()
	{
		foreach (EntityEntry<IHasTimestamps> entry in ChangeTracker.Entries<IHasTimestamps>())
		{
			switch (entry.State)
			{
				case EntityState.Added:
					entry.Entity.CreatedAt = DateTime.UtcNow;
					entry.Entity.UpdatedAt = DateTime.UtcNow;
					break;

				case EntityState.Modified:
					entry.Entity.UpdatedAt = DateTime.UtcNow;
					break;
			}
		}
	}
}
