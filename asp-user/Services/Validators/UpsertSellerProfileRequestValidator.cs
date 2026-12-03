using asp_user.Attributes;
using Com.Ecommerce.Aspnet.User;
using FluentValidation;

namespace asp_user.Services.Validators;

[RegisterValidator]
public class UpsertSellerProfileRequestValidator : AbstractValidator<UpsertSellerProfileRequest>
{
	public UpsertSellerProfileRequestValidator()
	{
		RuleFor(x => x.UserId).NotEmpty().Must(id => Guid.TryParse(id, out _)).WithMessage("UserId must be a valid UUID");
		RuleFor(x => x.ShopName).NotEmpty().MaximumLength(120);
		RuleFor(x => x.ShopSlug).NotEmpty().MaximumLength(120)
			.Matches("^[a-zA-Z0-9-]+$").WithMessage("ShopSlug can only contain letters, numbers, and hyphens");
	}
}
