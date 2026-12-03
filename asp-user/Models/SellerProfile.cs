using System.ComponentModel.DataAnnotations;
using System.ComponentModel.DataAnnotations.Schema;
using Microsoft.EntityFrameworkCore;

namespace asp_user.Models;

public enum SellerShopStatus : short
{
	Active = 1,
	Vacation = 2,
	Suspended = 3
}

[Table("seller_profiles")]
[Index(nameof(UserId), IsUnique = true)]
[Index(nameof(ShopSlug), IsUnique = true)]
public class SellerProfile : BaseModel<Guid>
{
	[Required, Column("user_id")]
	public Guid UserId { get; set; }

	[Required, MaxLength(120), Column("shop_name")]
	public string ShopName { get; set; } = null!;

	[Required, MaxLength(120), Column("shop_slug")]
	public string ShopSlug { get; set; } = null!;

	[MaxLength(2000), Column("description")]
	public string Description { get; set; } = string.Empty;

	[MaxLength(1024), Column("logo_url")]
	public string? LogoUrl { get; set; }

	[MaxLength(1024), Column("banner_url")]
	public string? BannerUrl { get; set; }

	[Column("pickup_address_id")]
	public Guid? PickupAddressId { get; set; }

	[Column("shop_status")]
	public SellerShopStatus ShopStatus { get; set; } = SellerShopStatus.Active;

	[Column("rating_avg", TypeName = "numeric(3,2)")]
	public decimal RatingAvg { get; set; } = 0m;

	[Column("total_sales")]
	public int TotalSales { get; set; } = 0;

	public User User { get; set; } = null!;
	public UserAddress? PickupAddress { get; set; }
}
