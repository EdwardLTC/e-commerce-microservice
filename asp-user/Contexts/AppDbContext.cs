using asp_user.Models;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.ChangeTracking;

namespace asp_user.Contexts;

public class AppDbContext(DbContextOptions<AppDbContext> options) : DbContext(options)
{
	public DbSet<User> Users { get; set; }
	public DbSet<UserAddress> UserAddresses { get; set; }
	public DbSet<SellerProfile> SellerProfiles { get; set; }

	public override int SaveChanges()
	{
		ApplyChangeTrackerHook();
		return base.SaveChanges();
	}

	public override async Task<int> SaveChangesAsync(CancellationToken cancellationToken = default(CancellationToken))
	{
		ApplyChangeTrackerHook();
		return await base.SaveChangesAsync(cancellationToken);
	}

	protected override void OnModelCreating(ModelBuilder modelBuilder)
	{
		modelBuilder.HasDefaultSchema("users");

		base.OnModelCreating(modelBuilder);

		modelBuilder.Entity<User>(entity =>
		{
			entity.Property(u => u.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.Property(u => u.Status)
				.HasDefaultValue(UserAccountStatus.Active)
				.HasSentinel(UserAccountStatus.Active);
			entity.HasIndex(u => u.PhoneNumber)
				.IsUnique()
				.HasFilter("phone_number IS NOT NULL");
			entity.HasQueryFilter(u => u.DeletedAt == null);
		});

		modelBuilder.Entity<UserAddress>(entity =>
		{
			entity.Property(a => a.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.HasQueryFilter(a => a.User.DeletedAt == null);
			entity.HasOne(a => a.User)
				.WithMany(u => u.Addresses)
				.HasForeignKey(a => a.UserId)
				.OnDelete(DeleteBehavior.Cascade);
			entity.HasIndex(a => a.UserId);
		});

		modelBuilder.Entity<SellerProfile>(entity =>
		{
			entity.Property(s => s.Id).HasDefaultValueSql("gen_random_uuid()");
			entity.Property(s => s.ShopStatus)
				.HasDefaultValue(SellerShopStatus.Active)
				.HasSentinel(SellerShopStatus.Active);
			entity.HasQueryFilter(s => s.User.DeletedAt == null);
			entity.HasOne(s => s.User)
				.WithOne(u => u.SellerProfile)
				.HasForeignKey<SellerProfile>(s => s.UserId)
				.OnDelete(DeleteBehavior.Cascade);
			entity.HasOne(s => s.PickupAddress)
				.WithMany()
				.HasForeignKey(s => s.PickupAddressId)
				.OnDelete(DeleteBehavior.SetNull);
		});
	}

	void ApplyChangeTrackerHook()
	{
		foreach (EntityEntry<IHasTimestamps> entry in ChangeTracker.Entries<IHasTimestamps>())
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
