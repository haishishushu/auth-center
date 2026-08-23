package io.github.haishishushu.authcenter.business.support.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import io.github.haishishushu.authcenter.business.support.exception.BusinessException;

class AvatarDataUrlValidatorTest {

    @Test
    void acceptsSupportedImageAndNormalizesEmptyValue() {
        String avatar = "data:image/png;base64,iVBORw0KGgo=";
        String jpgAlias = "data:image/jpg;base64,/9j/";
        String pngContentDeclaredAsJpeg = "data:image/jpeg;base64,iVBORw0KGgo=";

        assertThat(AvatarDataUrlValidator.normalize(avatar)).isEqualTo(avatar);
        assertThat(AvatarDataUrlValidator.normalize(jpgAlias))
                .isEqualTo("data:image/jpeg;base64,/9j/");
        assertThat(AvatarDataUrlValidator.normalize(pngContentDeclaredAsJpeg))
                .isEqualTo(pngContentDeclaredAsJpeg);
        assertThat(AvatarDataUrlValidator.normalize("")).isNull();
        assertThat(AvatarDataUrlValidator.normalize(null)).isNull();
    }

    @Test
    void rejectsUnsupportedOrMalformedDataUrl() {
        assertThatThrownBy(() -> AvatarDataUrlValidator.normalize(
                "data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="))
                .isInstanceOf(BusinessException.class)
                .hasMessage("头像仅支持 JPG/JPEG、PNG、WebP 格式，且不能超过 10 MB");
        assertThatThrownBy(() -> AvatarDataUrlValidator.normalize("data:image/png;base64,%%%"))
                .isInstanceOf(BusinessException.class);
    }
}
