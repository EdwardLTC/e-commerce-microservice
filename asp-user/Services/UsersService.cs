using asp_user.Attributes;
using asp_user.Contexts;
using asp_user.Models;
using Com.Ecommerce.Aspnet.User;
using Google.Protobuf.WellKnownTypes;
using Grpc.Core;
using Microsoft.EntityFrameworkCore;
using UserAddressEntity = asp_user.Models.UserAddress;
using SellerProfileEntity = asp_user.Models.SellerProfile;
using UserAddressProto = Com.Ecommerce.Aspnet.User.UserAddress;
using SellerProfileProto = Com.Ecommerce.Aspnet.User.SellerProfile;

namespace asp_user.Services;

[GrpcService]
public class UsersService(AppDbContext dbContext) : UserService.UserServiceBase
{
	public override async Task<UserProfile> GetUserById(GetUserByIdRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		User? user = await dbContext.Users
			.Include(u => u.SellerProfile)
			.AsNoTracking()
			.FirstOrDefaultAsync(u => u.Id == userId);

		if (user == null)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		return MapUserProfile(user);
	}

	public override async Task<UserProfile> GetUserByEmailAndPassword(GetUserByEmailAndPasswordRequest request,
		ServerCallContext context)
	{
		string normalizedEmail = request.Email.Trim().ToLowerInvariant();
		User? user = await dbContext.Users
			.Include(u => u.SellerProfile)
			.FirstOrDefaultAsync(u => u.Email == normalizedEmail);

		if (user == null)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		if (user.Status is UserAccountStatus.Suspended or UserAccountStatus.Banned or UserAccountStatus.Deactivated)
			throw new RpcException(new Status(StatusCode.PermissionDenied, $"Account is {user.Status}"));

		if (!BCrypt.Net.BCrypt.Verify(request.Password, user.Password))
			throw new RpcException(new Status(StatusCode.Unauthenticated, "Invalid password"));

		user.LastLoginAt = DateTime.UtcNow;
		await dbContext.SaveChangesAsync();

		return MapUserProfile(user);
	}

	public override async Task<UserProfile> CreateUser(CreateUserRequest request, ServerCallContext context)
	{
		string normalizedEmail = request.Email.Trim().ToLowerInvariant();
		string? normalizedPhone = string.IsNullOrWhiteSpace(request.PhoneNumber) ? null : request.PhoneNumber.Trim();

		bool exists = await dbContext.Users
			.IgnoreQueryFilters()
			.AnyAsync(u => u.Email == normalizedEmail || (normalizedPhone != null && u.PhoneNumber == normalizedPhone));

		if (exists)
			throw new RpcException(new Status(StatusCode.AlreadyExists, "User with this email or phone already exists"));

		User newUser = new()
		{
			Email = normalizedEmail,
			PhoneNumber = normalizedPhone,
			Password = BCrypt.Net.BCrypt.HashPassword(request.Password),
			Name = request.Name.Trim(),
			Status = UserAccountStatus.Active
		};

		dbContext.Users.Add(newUser);
		await dbContext.SaveChangesAsync();

		return MapUserProfile(newUser);
	}

	public override async Task<UserProfile> ChangePassword(ChangePasswordRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		User? user = await dbContext.Users
			.Include(u => u.SellerProfile)
			.FirstOrDefaultAsync(u => u.Id == userId);

		if (user == null)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		if (!BCrypt.Net.BCrypt.Verify(request.OldPassword, user.Password))
			throw new RpcException(new Status(StatusCode.Unauthenticated, "Invalid password"));

		user.Password = BCrypt.Net.BCrypt.HashPassword(request.NewPassword);
		await dbContext.SaveChangesAsync();

		return MapUserProfile(user);
	}

	public override async Task<UserProfile> UpdateUserProfile(UpdateUserProfileRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		User? user = await dbContext.Users
			.Include(u => u.SellerProfile)
			.FirstOrDefaultAsync(u => u.Id == userId);

		if (user == null)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		if (request.Name != null)
			user.Name = request.Name.Trim();

		if (request.PhoneNumber != null)
		{
			string? phone = string.IsNullOrWhiteSpace(request.PhoneNumber) ? null : request.PhoneNumber.Trim();
			if (phone != null && phone != user.PhoneNumber)
			{
				bool phoneTaken = await dbContext.Users.AnyAsync(u => u.PhoneNumber == phone && u.Id != userId);
				if (phoneTaken)
					throw new RpcException(new Status(StatusCode.AlreadyExists, "Phone number already in use"));
				user.PhoneVerifiedAt = null;
			}
			user.PhoneNumber = phone;
		}

		if (request.AvatarUrl != null)
			user.AvatarUrl = string.IsNullOrWhiteSpace(request.AvatarUrl) ? null : request.AvatarUrl.Trim();

		await dbContext.SaveChangesAsync();
		return MapUserProfile(user);
	}

	public override async Task<UserProfile> UpdateAccountStatus(UpdateAccountStatusRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		User? user = await dbContext.Users
			.Include(u => u.SellerProfile)
			.FirstOrDefaultAsync(u => u.Id == userId);

		if (user == null)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		if (request.Status == AccountStatus.Unspecified)
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Status is required"));

		user.Status = (UserAccountStatus)(short)request.Status;
		await dbContext.SaveChangesAsync();

		return MapUserProfile(user);
	}

	public override async Task<UserAddressProto> AddAddress(AddAddressRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		bool userExists = await dbContext.Users.AnyAsync(u => u.Id == userId);
		if (!userExists)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		if (request.IsDefaultShipping)
		{
			await dbContext.UserAddresses
				.Where(a => a.UserId == userId && a.IsDefaultShipping)
				.ExecuteUpdateAsync(s => s.SetProperty(a => a.IsDefaultShipping, false));
		}

		if (request.IsDefaultBilling)
		{
			await dbContext.UserAddresses
				.Where(a => a.UserId == userId && a.IsDefaultBilling)
				.ExecuteUpdateAsync(s => s.SetProperty(a => a.IsDefaultBilling, false));
		}

		UserAddressEntity address = new()
		{
			UserId = userId,
			Label = string.IsNullOrWhiteSpace(request.Label) ? "Home" : request.Label.Trim(),
			RecipientName = request.RecipientName.Trim(),
			PhoneNumber = request.PhoneNumber.Trim(),
			CountryCode = string.IsNullOrWhiteSpace(request.CountryCode) ? "VN" : request.CountryCode.Trim().ToUpperInvariant(),
			Province = request.Province.Trim(),
			District = request.District.Trim(),
			Ward = request.Ward?.Trim() ?? string.Empty,
			StreetLine = request.StreetLine.Trim(),
			PostalCode = request.PostalCode?.Trim() ?? string.Empty,
			IsDefaultShipping = request.IsDefaultShipping,
			IsDefaultBilling = request.IsDefaultBilling
		};

		dbContext.UserAddresses.Add(address);
		await dbContext.SaveChangesAsync();

		return MapUserAddress(address);
	}

	public override async Task<ListAddressesResponse> ListAddresses(ListAddressesRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		List<UserAddressEntity> addresses = await dbContext.UserAddresses
			.AsNoTracking()
			.Where(a => a.UserId == userId)
			.OrderByDescending(a => a.IsDefaultShipping)
			.ThenByDescending(a => a.UpdatedAt)
			.ToListAsync();

		ListAddressesResponse response = new();
		response.Addresses.AddRange(addresses.Select(MapUserAddress));
		return response;
	}

	public override async Task<UserAddressProto> UpdateAddress(UpdateAddressRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid addressId) || !Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid ID"));

		UserAddressEntity? address = await dbContext.UserAddresses
			.FirstOrDefaultAsync(a => a.Id == addressId && a.UserId == userId);

		if (address == null)
			throw new RpcException(new Status(StatusCode.NotFound, "Address not found"));

		if (request.Label != null) address.Label = request.Label.Trim();
		if (request.RecipientName != null) address.RecipientName = request.RecipientName.Trim();
		if (request.PhoneNumber != null) address.PhoneNumber = request.PhoneNumber.Trim();
		if (request.CountryCode != null) address.CountryCode = request.CountryCode.Trim().ToUpperInvariant();
		if (request.Province != null) address.Province = request.Province.Trim();
		if (request.District != null) address.District = request.District.Trim();
		if (request.Ward != null) address.Ward = request.Ward.Trim();
		if (request.StreetLine != null) address.StreetLine = request.StreetLine.Trim();
		if (request.PostalCode != null) address.PostalCode = request.PostalCode.Trim();

		if (request.IsDefaultShipping is true)
		{
			await dbContext.UserAddresses
				.Where(a => a.UserId == userId && a.Id != addressId && a.IsDefaultShipping)
				.ExecuteUpdateAsync(s => s.SetProperty(a => a.IsDefaultShipping, false));
			address.IsDefaultShipping = true;
		}
		else if (request.IsDefaultShipping is false)
		{
			address.IsDefaultShipping = false;
		}

		if (request.IsDefaultBilling is true)
		{
			await dbContext.UserAddresses
				.Where(a => a.UserId == userId && a.Id != addressId && a.IsDefaultBilling)
				.ExecuteUpdateAsync(s => s.SetProperty(a => a.IsDefaultBilling, false));
			address.IsDefaultBilling = true;
		}
		else if (request.IsDefaultBilling is false)
		{
			address.IsDefaultBilling = false;
		}

		await dbContext.SaveChangesAsync();
		return MapUserAddress(address);
	}

	public override async Task<Empty> DeleteAddress(DeleteAddressRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.Id, out Guid addressId) || !Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid ID"));

		int deleted = await dbContext.UserAddresses
			.Where(a => a.Id == addressId && a.UserId == userId)
			.ExecuteDeleteAsync();

		if (deleted == 0)
			throw new RpcException(new Status(StatusCode.NotFound, "Address not found"));

		return new Empty();
	}

	public override async Task<SellerProfileProto> UpsertSellerProfile(UpsertSellerProfileRequest request, ServerCallContext context)
	{
		if (!Guid.TryParse(request.UserId, out Guid userId))
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));

		bool userExists = await dbContext.Users.AnyAsync(u => u.Id == userId);
		if (!userExists)
			throw new RpcException(new Status(StatusCode.NotFound, "User not found"));

		string slug = request.ShopSlug.Trim().ToLowerInvariant();
		bool slugTaken = await dbContext.SellerProfiles.AnyAsync(s => s.ShopSlug == slug && s.UserId != userId);
		if (slugTaken)
			throw new RpcException(new Status(StatusCode.AlreadyExists, "Shop slug already exists"));

		Guid? pickupAddressId = null;
		if (!string.IsNullOrWhiteSpace(request.PickupAddressId))
		{
			if (!Guid.TryParse(request.PickupAddressId, out Guid parsedAddr))
				throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid pickup address ID"));

			bool addressOwned = await dbContext.UserAddresses.AnyAsync(a => a.Id == parsedAddr && a.UserId == userId);
			if (!addressOwned)
				throw new RpcException(new Status(StatusCode.NotFound, "Pickup address not found for this user"));
			pickupAddressId = parsedAddr;
		}

		SellerProfileEntity? profile = await dbContext.SellerProfiles
			.FirstOrDefaultAsync(s => s.UserId == userId);

		if (profile == null)
		{
			profile = new SellerProfileEntity
			{
				UserId = userId,
				ShopName = request.ShopName.Trim(),
				ShopSlug = slug,
				Description = request.Description?.Trim() ?? string.Empty,
				LogoUrl = request.LogoUrl?.Trim(),
				BannerUrl = request.BannerUrl?.Trim(),
				PickupAddressId = pickupAddressId,
				ShopStatus = request.ShopStatus == ShopStatus.Unspecified
					? SellerShopStatus.Active
					: (SellerShopStatus)(short)request.ShopStatus
			};
			dbContext.SellerProfiles.Add(profile);
		}
		else
		{
			profile.ShopName = request.ShopName.Trim();
			profile.ShopSlug = slug;
			if (request.Description != null) profile.Description = request.Description.Trim();
			if (request.LogoUrl != null) profile.LogoUrl = request.LogoUrl.Trim();
			if (request.BannerUrl != null) profile.BannerUrl = request.BannerUrl.Trim();
			if (request.PickupAddressId != null) profile.PickupAddressId = pickupAddressId;
			if (request.ShopStatus != ShopStatus.Unspecified)
				profile.ShopStatus = (SellerShopStatus)(short)request.ShopStatus;
		}

		await dbContext.SaveChangesAsync();
		return MapSellerProfile(profile);
	}

	public override async Task<SellerProfileProto> GetSellerProfile(GetSellerProfileRequest request, ServerCallContext context)
	{
		SellerProfileEntity? profile = null;

		if (!string.IsNullOrWhiteSpace(request.UserId))
		{
			if (!Guid.TryParse(request.UserId, out Guid userId))
				throw new RpcException(new Status(StatusCode.InvalidArgument, "Invalid user ID"));
			profile = await dbContext.SellerProfiles.AsNoTracking().FirstOrDefaultAsync(s => s.UserId == userId);
		}
		else if (!string.IsNullOrWhiteSpace(request.ShopSlug))
		{
			string slug = request.ShopSlug.Trim().ToLowerInvariant();
			profile = await dbContext.SellerProfiles.AsNoTracking().FirstOrDefaultAsync(s => s.ShopSlug == slug);
		}
		else
		{
			throw new RpcException(new Status(StatusCode.InvalidArgument, "Provide userId or shopSlug"));
		}

		if (profile == null)
			throw new RpcException(new Status(StatusCode.NotFound, "Seller profile not found"));

		return MapSellerProfile(profile);
	}

	static UserProfile MapUserProfile(User user)
	{
		UserProfile profile = new()
		{
			Id = user.Id.ToString(),
			Name = user.Name,
			Email = user.Email,
			PhoneNumber = user.PhoneNumber ?? string.Empty,
			AvatarUrl = user.AvatarUrl ?? string.Empty,
			Status = (AccountStatus)(short)user.Status,
			EmailVerified = user.EmailVerifiedAt.HasValue,
			PhoneVerified = user.PhoneVerifiedAt.HasValue,
			CreatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(user.CreatedAt, DateTimeKind.Utc)),
			UpdatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(user.UpdatedAt, DateTimeKind.Utc))
		};

		if (user.SellerProfile != null)
		{
			profile.SellerProfile = new SellerSummary
			{
				Id = user.SellerProfile.Id.ToString(),
				ShopName = user.SellerProfile.ShopName,
				ShopSlug = user.SellerProfile.ShopSlug,
				LogoUrl = user.SellerProfile.LogoUrl ?? string.Empty,
				ShopStatus = (ShopStatus)(short)user.SellerProfile.ShopStatus
			};
		}

		return profile;
	}

	static UserAddressProto MapUserAddress(UserAddressEntity address) => new()
	{
		Id = address.Id.ToString(),
		UserId = address.UserId.ToString(),
		Label = address.Label,
		RecipientName = address.RecipientName,
		PhoneNumber = address.PhoneNumber,
		CountryCode = address.CountryCode,
		Province = address.Province,
		District = address.District,
		Ward = address.Ward,
		StreetLine = address.StreetLine,
		PostalCode = address.PostalCode,
		IsDefaultShipping = address.IsDefaultShipping,
		IsDefaultBilling = address.IsDefaultBilling,
		CreatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(address.CreatedAt, DateTimeKind.Utc)),
		UpdatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(address.UpdatedAt, DateTimeKind.Utc))
	};

	static SellerProfileProto MapSellerProfile(SellerProfileEntity seller) => new()
	{
		Id = seller.Id.ToString(),
		UserId = seller.UserId.ToString(),
		ShopName = seller.ShopName,
		ShopSlug = seller.ShopSlug,
		Description = seller.Description,
		LogoUrl = seller.LogoUrl ?? string.Empty,
		BannerUrl = seller.BannerUrl ?? string.Empty,
		PickupAddressId = seller.PickupAddressId?.ToString() ?? string.Empty,
		ShopStatus = (ShopStatus)(short)seller.ShopStatus,
		RatingAvg = (double)seller.RatingAvg,
		TotalSales = seller.TotalSales,
		CreatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(seller.CreatedAt, DateTimeKind.Utc)),
		UpdatedAt = Timestamp.FromDateTime(DateTime.SpecifyKind(seller.UpdatedAt, DateTimeKind.Utc))
	};
}
