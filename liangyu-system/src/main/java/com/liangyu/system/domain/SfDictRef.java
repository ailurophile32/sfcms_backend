package com.liangyu.system.domain;

import java.io.Serializable;
import lombok.Data;

/**
 * Business dictionary page reference.
 */
@Data
public class SfDictRef implements Serializable
{
    private static final long serialVersionUID = 1L;

    private Long refId;

    private Long dictId;

    private Long menuId;

    private String menuName;

    private String createBy;
}
